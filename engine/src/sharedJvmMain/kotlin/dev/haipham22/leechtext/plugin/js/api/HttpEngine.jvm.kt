package dev.haipham22.leechtext.plugin.js.api

import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.util.SSLUtils
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * JVM actual của HTTP executor (P5.2c) — OkHttpClient (di chuyển từ Http.java companion):
 * lenient SSL match vBooks Android, timeout 90s. Retry 429/503 xử lý ở Http common.
 */
internal actual fun httpExecute(
    spec: HttpSpec,
    log: EngineLogger,
): HttpResult {
    val builder =
        try {
            Request.Builder().url(spec.url)
        } catch (e: IllegalArgumentException) {
            // URL rác từ plugin (object stringify, relative...) — fail sạch
            log.add("[Http] URL không hợp lệ: ${spec.url.take(80)}")
            throw java.io.IOException("Invalid URL: ${spec.url.take(120)}", e)
        }

    for ((k, v) in spec.headers) builder.header(k, v)

    val body =
        spec.body?.toRequestBody(
            (spec.bodyContentType ?: "application/octet-stream").toMediaType(),
        ) ?: if (spec.method in setOf("POST", "PUT", "PATCH")) {
            ByteArray(0).toRequestBody(
                (spec.bodyContentType ?: "application/x-www-form-urlencoded").toMediaType(),
            )
        } else {
            null
        }

    val request = builder.method(spec.method, body).build()

    CLIENT.newCall(request).execute().use { response: Response ->
        val headers = HashMap<String, String>()
        for (name in response.headers.names()) {
            headers[name] = response.header(name) ?: ""
        }
        // Gộp TẤT CẢ các header Set-Cookie (nhiều site Laravel như TruyenVN gửi XSRF-TOKEN + session riêng biệt,
        // HTTP/2 trả tên chữ thường "set-cookie" → bản cũ bị ghi đè / mất cookie → lỗi HTTP 419!)
        val allSetCookies = response.headers("Set-Cookie")
        if (allSetCookies.isNotEmpty()) {
            val merged =
                allSetCookies
                    .map { it.substringBefore(';').trim() }
                    .filter { it.contains('=') }
                    .joinToString("; ")
            if (merged.isNotEmpty()) headers["Set-Cookie"] = merged
        }
        // X-Final-Url cho Html.parseUrl baseUri (URL cuối sau redirect)
        headers["X-Final-Url"] = response.request.url.toString()
        return HttpResult(
            code = response.code,
            message = response.message,
            headers = headers,
            body = response.body.bytes(),
        )
    }
}

/**
 * DNS fallback qua DoH (Cloudflare 1.1.1.1 → Google 8.8.8.8) khi DNS nhà mạng chặn/trả IP giả
 * (NXDOMAIN hoặc 127.0.0.1/0.0.0.0 cho domain công khai như sangtacviet/lacatruyen).
 * Không đụng localhost/IP cục bộ, cache 5 phút để không tốn round-trip thừa.
 */
private object FallbackDohDns : okhttp3.Dns {
    private val dohClient =
        OkHttpClient
            .Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<java.net.InetAddress>>>()
    private val IP_REGEX = Regex(""""data"\s*:\s*"(\d{1,3}(?:\.\d{1,3}){3})"""")
    private const val TTL_MS = 5 * 60 * 1000L

    override fun lookup(hostname: String): List<java.net.InetAddress> {
        val lower = hostname.lowercase()
        val isLocal = lower == "localhost" || lower.endsWith(".local") || lower.matches(Regex("""\d+\.\d+\.\d+\.\d+"""))
        val systemAddrs =
            try {
                okhttp3.Dns.SYSTEM.lookup(hostname)
            } catch (e: java.net.UnknownHostException) {
                if (isLocal) throw e
                resolveViaDoh(lower) ?: throw e
            }
        if (isLocal) return systemAddrs
        val poisoned = systemAddrs.all { it.isLoopbackAddress || it.isAnyLocalAddress }
        if (!poisoned) return systemAddrs
        return resolveViaDoh(lower) ?: systemAddrs
    }

    private fun resolveViaDoh(host: String): List<java.net.InetAddress>? {
        val now = System.currentTimeMillis()
        cache[host]?.let { (exp, addrs) -> if (now < exp) return addrs }
        val encoded = java.net.URLEncoder.encode(host, "UTF-8")
        val endpoints =
            listOf(
                "https://1.1.1.1/dns-query?name=$encoded&type=A",
                "https://8.8.8.8/resolve?name=$encoded&type=A",
            )
        for (url in endpoints) {
            val addrs =
                runCatching {
                    val req = Request.Builder().url(url).header("Accept", "application/dns-json").build()
                    dohClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList()
                        val body = resp.body.string()
                        IP_REGEX
                            .findAll(body)
                            .mapNotNull { runCatching { java.net.InetAddress.getByName(it.groupValues[1]) }.getOrNull() }
                            .filterNot { it.isLoopbackAddress || it.isAnyLocalAddress }
                            .toList()
                    }
                }.getOrDefault(emptyList())
            if (addrs.isNotEmpty()) {
                cache[host] = (now + TTL_MS) to addrs
                return addrs
            }
        }
        return null
    }
}

/** OkHttp client lenient SSL (match vBooks Android) + DoH fallback khi ISP chặn DNS. */
internal val HTTP_CLIENT: OkHttpClient =
    OkHttpClient
        .Builder()
        .dns(FallbackDohDns)
        .connectTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .sslSocketFactory(
            SSLUtils.createLenientSSLContext().socketFactory,
            SSLUtils.createLenientTrustManager()[0] as javax.net.ssl.X509TrustManager,
        ).hostnameVerifier(SSLUtils.createLenientHostnameVerifier())
        .build()

private val CLIENT: OkHttpClient get() = HTTP_CLIENT

/** Fallback Browser — Android/iOS: WebView solver qua bridge; desktop JVM: Playwright reflection. */
internal actual fun browserFetchHtml(
    url: String?,
    log: EngineLogger,
): String? {
    if (url == null) return null
    // Android/iOS — UI layer đăng ký WebView solver lúc khởi động
    BrowserSolverBridge.solver?.let { solver ->
        return try {
            solver(url, 120_000)
        } catch (e: Exception) {
            log.add("[Http] WebView solver failed: ${e.message}")
            null
        }
    }
    // Desktop JVM — Playwright reflection như Http.java bản gốc
    return try {
        val browserClass = Class.forName("dev.haipham22.leechtext.plugin.js.api.Browser")
        val browser = browserClass.getMethod("create").invoke(null)
        val launchMethod = browserClass.getMethod("launch", String::class.java, Int::class.javaPrimitiveType)
        // 60s — đủ thời gian user bấm Turnstile trong cửa sổ Chrome headful
        val doc = launchMethod.invoke(browser, url, 60_000)
        val closeMethod = browserClass.getMethod("close")
        try {
            (doc as? JSDocument)?.html()
        } finally {
            closeMethod.invoke(browser)
        }
    } catch (e: Exception) {
        log.add("[Http] Browser fallback failed: ${e.message}")
        null
    }
}

internal actual fun sleepMs(ms: Long) {
    Thread.sleep(ms)
}
