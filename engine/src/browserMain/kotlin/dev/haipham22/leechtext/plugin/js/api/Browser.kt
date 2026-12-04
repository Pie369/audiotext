package dev.haipham22.leechtext.plugin.js.api

import com.fleeksoft.ksoup.Ksoup
import dev.haipham22.leechtext.EngineConfig
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.util.CookiesUtils
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.LeechJson
import kotlinx.serialization.Serializable

/**
 * Browser API (vBook extension-api) — Playwright headless Chromium.
 * Hỗ trợ: launch (sync/async), waitUrl (network intercept), block, urls, callJs,
 * getVariable, html, setUserAgent, close. Pass Cloudflare 5s challenge.
 *
 * Desktop JVM only — Android/web sẽ thấy lỗi rõ ràng (D1 trong checklist).
 */
@Suppress("TooManyFunctions") // API surface cho plugin JS — số hàm mirror đúng API vBook, không tách
class Browser private constructor(
    private val log: EngineLogger,
) {
    private var playwright: com.microsoft.playwright.Playwright? = null
    private var browserInstance: com.microsoft.playwright.Browser? = null
    private var context: com.microsoft.playwright.BrowserContext? = null
    private var ownsContext: Boolean = true
    private var page: com.microsoft.playwright.Page? = null
    private val blockedUrls = mutableListOf<String>()
    private val interceptedUrls = mutableListOf<String>()
    private var userAgent: String? = null
    private var headlessMode: Boolean = true
    private var lastLaunchError: String? = null
    private var pendingCookies: Pair<String, List<com.microsoft.playwright.options.Cookie>>? = null

    companion object {
        /** Playwright Java bắt buộc mọi API (Browser/Context/Page) chạy trên ĐÚNG 1 thread tạo nó.
         * Dùng single-thread executor chuyên biệt giúp chia sẻ 1 phiên Chrome sống xuyên suốt mọi
         * luồng Kotlin IoDispatcher (đọc chính + pre-fetch nền) an toàn tuyệt đối 100%! */
        private val pwExecutor: java.util.concurrent.ExecutorService =
            java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                Thread(r, "audiotext-playwright").apply { isDaemon = true }
            }

        @Volatile
        private var pwThreadId: Long = -1L

        private fun <T> onPwThread(block: () -> T): T {
            if (Thread.currentThread().id == pwThreadId) return block()
            return try {
                pwExecutor.submit(
                    java.util.concurrent.Callable {
                        pwThreadId = Thread.currentThread().id
                        block()
                    },
                ).get()
            } catch (e: java.util.concurrent.ExecutionException) {
                throw e.cause ?: e
            }
        }

        @Volatile
        private var sharedPlaywright: com.microsoft.playwright.Playwright? = null
        @Volatile
        private var sharedHeadlessBrowser: com.microsoft.playwright.Browser? = null
        @Volatile
        private var sharedHeadlessContext: com.microsoft.playwright.BrowserContext? = null
        private val sharedLock = Any()

        private fun detectSystemBrowserChannel(): String? {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            if (java.io.File("/Applications/Google Chrome.app").exists()) return "chrome"
            if (os.contains("win")) {
                val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
                val chromeCandidates =
                    listOfNotNull(
                        "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
                        "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe",
                        localAppData.takeIf { it.isNotBlank() }?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" },
                    )
                if (chromeCandidates.any { java.io.File(it).exists() }) return "chrome"
                val edgeCandidates =
                    listOfNotNull(
                        "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe",
                        "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe",
                        localAppData.takeIf { it.isNotBlank() }?.let { "$it\\Microsoft\\Edge\\Application\\msedge.exe" },
                    )
                if (edgeCandidates.any { java.io.File(it).exists() }) return "msedge"
            }
            if (os.contains("linux")) {
                if (java.io.File("/usr/bin/google-chrome").exists() ||
                    java.io.File("/usr/bin/google-chrome-stable").exists()
                ) {
                    return "chrome"
                }
            }
            return null
        }

        private fun hasGraphicalDisplay(): Boolean {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            if (os.contains("linux")) {
                val hasEnv = !System.getenv("DISPLAY").isNullOrBlank() || !System.getenv("WAYLAND_DISPLAY").isNullOrBlank()
                if (!hasEnv) return false
            }
            return runCatching { !java.awt.GraphicsEnvironment.isHeadless() }.getOrDefault(os.contains("win") || os.contains("mac"))
        }

        private fun playwright(log: EngineLogger): com.microsoft.playwright.Playwright {
            if (sharedPlaywright == null) {
                synchronized(this) {
                    if (sharedPlaywright == null) {
                        val env = HashMap<String, String>(System.getenv())
                        // Chỉ bỏ qua tải Chromium khi máy đã có Chrome/Edge sẵn
                        if (detectSystemBrowserChannel() != null) {
                            env["PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD"] = "1"
                        }
                        log.add("[Browser] Starting Playwright...")
                        sharedPlaywright =
                            com.microsoft.playwright.Playwright
                                .create(
                                    com.microsoft.playwright.Playwright
                                        .CreateOptions()
                                        .setEnv(env),
                                )
                    }
                }
            }
            return sharedPlaywright!!
        }

        /** Logger-less entry cho reflection (Engine.newBrowser / Http fallback Browser) —
         * dùng backend platform y hệt facade EngineLog cũ. */
        @JvmStatic
        fun create(): Browser = create(dev.haipham22.leechtext.log.platformEngineLogger())

        @JvmStatic
        fun create(log: EngineLogger): Browser = Browser(log)

        /** Stealth tối giản — chỉ ẩn navigator.webdriver, KHÔNG giả mạo plugins/window.chrome trên Chrome thật. */
        private const val STEALTH_JS = """
            Object.defineProperty(navigator, 'webdriver', {get: () => undefined});
        """

        private fun cookieFile() = java.io.File(EnginePaths.dataDir.toFile(), "tools/browser-cookies.json")

        /**
         * Không khôi phục cookie cũ trên disk cho Sáng Tác Việt (tránh nhiễm cookie anti-crawler cũ);
         * phiên sống trong sharedHeadlessContext sẽ giữ nguyên session thật xuyên suốt quá trình đọc!
         */
        private fun isExcludedDiskCookie(
            domain: String?,
            name: String?,
        ): Boolean {
            val d = domain.orEmpty().lowercase()
            return d.contains("sangtacviet")
        }

        /** Persist cookie browser xuống disk (giữ clearance CF, bỏ qua cookie STV để tránh nhiễm chéo giữa các phiên). */
        private fun saveCookies(cookies: List<com.microsoft.playwright.options.Cookie>) {
            try {
                val filtered = cookies.filterNot { isExcludedDiskCookie(it.domain, it.name) }
                val f = cookieFile()
                f.parentFile?.mkdirs()
                f.writeText(LeechJson.encodeToString(filtered.map { it.toDto() }))
            } catch (_: Exception) {
                // Persist cookie là best-effort
            }
        }

        /** Nạp lại cookie đã persist vào context mới (bỏ qua cookie STV cũ). */
        private fun restoreCookies(
            context: com.microsoft.playwright.BrowserContext,
            log: EngineLogger,
        ) {
            try {
                val f = cookieFile()
                if (!f.exists()) return
                val cookies =
                    LeechJson
                        .decodeFromString<List<CookieDto>>(f.readText())
                        .filterNot { isExcludedDiskCookie(it.domain, it.name) }
                        .map { it.toCookie() }
                if (cookies.isNotEmpty()) {
                    context.addCookies(cookies)
                    log.add("[Browser] Restored ${cookies.size} cookies từ disk")
                }
            } catch (_: Exception) {
                // Cookie cache hỏng/không parse được thì bỏ qua
            }
        }

        private fun launchChromium(
            pw: com.microsoft.playwright.Playwright,
            headless: Boolean,
            log: EngineLogger,
        ): com.microsoft.playwright.Browser {
            val baseArgs =
                buildList {
                    if (headless) add("--headless=new")
                    add("--disable-blink-features=AutomationControlled")
                    add("--window-size=1366,768")
                }
            val detected = detectSystemBrowserChannel()
            val channelsToTry =
                buildList<String?> {
                    if (detected != null) add(detected)
                    if (detected == "chrome") add("msedge")
                    add(null)
                }.distinct()
            var lastError: Exception? = null
            for (ch in channelsToTry) {
                try {
                    val launchOpts =
                        com.microsoft.playwright.BrowserType
                            .LaunchOptions()
                            .setHeadless(headless)
                            .setArgs(baseArgs)
                    if (ch != null) launchOpts.setChannel(ch)
                    return pw.chromium().launch(launchOpts)
                } catch (e: Exception) {
                    lastError = e
                    log.add("[Browser] Launch channel=${ch ?: "chromium"} failed: ${e.message}")
                }
            }
            throw lastError ?: IllegalStateException("Không khởi chạy được trình duyệt Chromium/Chrome/Edge")
        }

        /** Lấy hoặc tạo shared headless BrowserContext — dùng User-Agent thật của Chrome đang cài trên máy! */
        private fun getOrCreateSharedHeadlessContext(log: EngineLogger): com.microsoft.playwright.BrowserContext =
            synchronized(sharedLock) {
                val existingBrowser = sharedHeadlessBrowser
                val existingCtx = sharedHeadlessContext
                if (existingBrowser != null && existingBrowser.isConnected && existingCtx != null) {
                    return@synchronized existingCtx
                }
                runCatching { existingCtx?.close() }
                runCatching { existingBrowser?.close() }
                val pw = playwright(log)
                val br = launchChromium(pw, headless = true, log = log)
                val ctxOptions =
                    com.microsoft.playwright.Browser
                        .NewContextOptions()
                        .setViewportSize(1366, 768)
                        .setLocale("vi-VN")
                // KHÔNG ghi đè setUserAgent — để Chrome dùng đúng User-Agent & Sec-CH-UA thật của chính nó!
                val ctx = br.newContext(ctxOptions)
                restoreCookies(ctx, log)
                ctx.addInitScript(STEALTH_JS)
                sharedHeadlessBrowser = br
                sharedHeadlessContext = ctx
                ctx
            }
    }

    private fun ensurePage(): com.microsoft.playwright.Page {
        if (page == null) {
            if (headlessMode && userAgent == null) {
                val sharedCtx = getOrCreateSharedHeadlessContext(log)
                context = sharedCtx
                ownsContext = false
                val p = synchronized(sharedLock) { sharedCtx.newPage() }
                p.route("**/*") { route ->
                    val url = route.request().url()
                    interceptedUrls.add(url)
                    if (blockedUrls.any { url.contains(it) }) {
                        route.abort()
                    } else {
                        route.resume()
                    }
                }
                page = p
                log.add("[Browser] Page ready (Chrome headless shared session)")
            } else {
                val pw = playwright(log)
                browserInstance = launchChromium(pw, headless = headlessMode, log = log)
                val ctxOptions =
                    com.microsoft.playwright.Browser
                        .NewContextOptions()
                        .setViewportSize(1366, 768)
                        .setLocale("vi-VN")
                if (userAgent != null) {
                    ctxOptions.setUserAgent(userAgent)
                }
                context = browserInstance!!.newContext(ctxOptions)
                ownsContext = true
                restoreCookies(context!!, log)
                context!!.addInitScript(STEALTH_JS)
                context!!.route("**/*") { route ->
                    val url = route.request().url()
                    interceptedUrls.add(url)
                    if (blockedUrls.any { url.contains(it) }) {
                        route.abort()
                    } else {
                        route.resume()
                    }
                }
                page = context!!.newPage()
                log.add("[Browser] Page ready (${if (headlessMode) "Chrome headless" else "Chrome visible"})")
            }
            pendingCookies?.let { (origin, cookies) ->
                runCatching {
                    page!!.context().addCookies(cookies)
                    log.add("[Browser] Injected ${cookies.size} user cookies for $origin")
                }
            }
        }
        return page!!
    }

    /** Navigate + đợi load. timeout ms (default 10s). Trả JSDocument. */
    @JvmOverloads
    fun launch(
        url: String,
        timeout: Int = 10_000,
    ): Any? = onPwThread {
        lastLaunchError = null
        try {
            val p = ensurePage()
            p.navigate(
                url,
                com.microsoft.playwright.Page
                    .NavigateOptions()
                    .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(timeout.toDouble()),
            )
            log.add("[Browser] Launched: $url")
            waitForChallengeClear(timeout.toLong())
            // Di chuột thật (isTrusted=true) để kích hoạt script nạp nội dung trên các web yêu cầu tương tác (như Sáng Tác Việt)
            runCatching { p.mouse().move(240.0, 260.0) }
            val content = p.content()
            JSDocument(Ksoup.parse(content, p.url()))
        } catch (e: Exception) {
            lastLaunchError = e.message ?: e::class.simpleName
            log.add("[Browser] Launch failed: ${e.message}")
            null
        }
    }

    /**
     * Mở cửa sổ trình duyệt hiển thị trực tiếp để người dùng tự xác thực (CAPTCHA/đăng nhập)
     * khi trang web yêu cầu, sau đó lưu cookie phiên để các chương sau chạy nền mượt mà.
     */
    @JvmOverloads
    fun launchVisible(
        url: String,
        timeout: Int = 120_000,
    ): Any? {
        if (!hasGraphicalDisplay()) {
            lastLaunchError = "Môi trường không có màn hình đồ họa để mở trình duyệt xác thực."
            log.add("[Browser] launchVisible skipped: no graphical display")
            return null
        }
        close()
        headlessMode = false
        return launch(url, timeout)
    }

    fun lastError(): String? = lastLaunchError

    fun isClosed(): Boolean = try {
        onPwThread { page?.isClosed() ?: true }
    } catch (_: Exception) {
        true
    }

    /**
     * Đợi Cloudflare challenge tự clear — trang challenge cũng NETWORKIDLE (script load
     * xong rồi chờ ~5s reload), nên lấy content ngay là lấy nhầm "Just a moment...".
     * Cửa sổ headful hiện ra cho user bấm Turnstile nếu cần. Poll tới khi hết marker
     * challenge (2 lần sạch liên tiếp — tránh bắt trang transition) hoặc hết timeout.
     */
    private fun waitForChallengeClear(timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var cleanPolls = 0
        while (System.currentTimeMillis() < deadline) {
            val content =
                try {
                    page?.content() ?: return
                } catch (_: Exception) {
                    cleanPolls = 0
                    Thread.sleep(500)
                    continue
                }
            cleanPolls = if (isChallengePage(content) || content.length < 2000) 0 else cleanPolls + 1
            if (cleanPolls >= 2) return
            Thread.sleep(500)
        }
        log.add("[Browser] Challenge chưa clear sau ${timeoutMs}ms")
    }

    private fun isChallengePage(content: String): Boolean = content.contains("challenge-platform") || content.contains("cf_chl_opt") ||
        content.contains("Just a moment...") || content.contains("__cf_chl_jschl_tk__")

    /** Navigate async — không đợi load, dùng kèm waitUrl + html. */
    fun launchAsync(url: String) {
        onPwThread {
            try {
                val p = ensurePage()
                p.navigate(
                    url,
                    com.microsoft.playwright.Page
                        .NavigateOptions()
                        .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.COMMIT),
                )
                log.add("[Browser] LaunchAsync: $url")
            } catch (e: Exception) {
                log.add("[Browser] LaunchAsync failed: ${e.message}")
            }
        }
    }

    /** Đợi network request match 1 trong patterns. timeout ms. Trả true nếu match. */
    fun waitUrl(
        patterns: Array<String>,
        timeout: Int = 15_000,
    ): Boolean = try {
        onPwThread {
            val p = ensurePage()
            val patternRegex = patterns.joinToString("|") { Regex.escape(it).replace("\\*", ".*") }
            val javaPattern =
                java.util.regex.Pattern
                    .compile(patternRegex)
            p.waitForRequest(
                javaPattern,
                com.microsoft.playwright.Page
                    .WaitForRequestOptions()
                    .setTimeout(timeout.toDouble()),
                null,
            )
            true
        }
    } catch (e: Exception) {
        log.add("[Browser] waitUrl timeout: ${e.message}")
        false
    }

    /** Lấy HTML hiện tại. timeout ms. Trả JSDocument. */
    @JvmOverloads
    @Suppress("UnusedParameter") // vBook API compat — timeout toàn cục lo
    fun html(timeout: Int = 5_000): Any? = try {
        onPwThread {
            val p = ensurePage()
            val content = p.content()
            log.add("[Browser] HTML: ${content.length} bytes")
            JSDocument(Ksoup.parse(content, p.url()))
        }
    } catch (e: Exception) {
        log.add("[Browser] html failed: ${e.message}")
        JSDocument(Ksoup.parse("", ""))
    }

    /** Thực thi JS trong page, trả kết quả. */
    @JvmOverloads
    @Suppress("UnusedParameter") // vBook API compat
    fun callJs(
        script: String,
        timeout: Int = 5_000,
    ): Any? = try {
        onPwThread {
            val p = ensurePage()
            val result = p.evaluate(script)
            log.add("[Browser] callJs OK: ${result?.toString()?.take(80)}")
            result
        }
    } catch (e: Exception) {
        log.add("[Browser] callJs failed: ${e.message}")
        null
    }

    /** Lấy giá trị JS variable (vd "window.__TOKEN__"). */
    @JvmOverloads
    fun getVariable(
        name: String,
        timeout: Int = 5_000,
    ): Any? = callJs("() => { try { return $name; } catch(e) { return null; } }", timeout)

    /** Chặn URLs chứa pattern (ads, tracker...). Áp cho request sau này. */
    fun block(urls: Array<String>) {
        blockedUrls.addAll(urls)
        log.add("[Browser] Blocked: ${urls.joinToString()}")
    }

    /** URLs đã intercept (sau khi block áp dụng). */
    fun urls(): Array<String> = interceptedUrls.toTypedArray()

    /** Set User-Agent cho request tiếp theo (phải gọi trước launch). */
    fun setUserAgent(ua: String): Browser {
        userAgent = ua
        return this
    }

    /**
     * Nạp chuỗi Cookie (vd "access=...; useri2=...; PHPSESSID=...") vào context trình duyệt
     * cho tên miền của [targetUrl] trước khi gọi [launch]. Hỗ trợ đăng nhập tài khoản STV/web khác.
     */
    fun setCookies(
        targetUrl: String,
        cookieHeader: String?,
    ): Browser {
        val raw = cookieHeader?.replace("\r", " ")?.replace("\n", " ")?.trim().orEmpty()
        if (raw.isEmpty() || targetUrl.isBlank()) return this
        val clean = raw.removePrefix("Cookie:").removePrefix("cookie:").trim()
        val origin =
            runCatching {
                val uri = java.net.URI(targetUrl)
                "${uri.scheme ?: "https"}://${uri.host}/"
            }.getOrDefault(targetUrl)
        val parsed =
            clean
                .split(";")
                .mapNotNull { part ->
                    val eq = part.indexOf('=')
                    if (eq <= 0) {
                        null
                    } else {
                        val name = part.substring(0, eq).trim()
                        val value = part.substring(eq + 1).trim()
                        if (name.isEmpty()) {
                            null
                        } else {
                            com.microsoft.playwright.options.Cookie(name, value).setUrl(origin)
                        }
                    }
                }
        if (parsed.isEmpty()) return this
        pendingCookies = origin to parsed
        if (page != null) {
            runCatching {
                onPwThread {
                    page?.context()?.addCookies(parsed)
                    log.add("[Browser] Injected ${parsed.size} user cookies for $origin")
                }
            }
        }
        return this
    }

    /** URL hiện tại của page. */
    fun url(): String = try {
        onPwThread { page?.url() ?: "" }
    } catch (e: Exception) {
        ""
    }

    /** Title hiện tại. */
    fun title(): String = try {
        onPwThread { page?.title() ?: "" }
    } catch (e: Exception) {
        ""
    }

    /** Đóng tab hiện tại (giữ sharedHeadlessContext sống cho các chương tiếp theo; đóng hẳn nếu ownsContext). */
    fun close() {
        runCatching {
            onPwThread {
                syncCookies()
                try {
                    val curCookies = context?.cookies()
                    if (curCookies != null) {
                        saveCookies(curCookies)
                        // Nếu vừa xác thực CAPTCHA trong cửa sổ visible (ownsContext=true) → đồng bộ cookie sang sharedHeadlessContext!
                        if (ownsContext && !headlessMode) {
                            sharedHeadlessContext?.let { shared ->
                                runCatching { shared.addCookies(curCookies) }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Browser có thể đã chết — bỏ qua
                }
                try {
                    if (ownsContext) {
                        context?.close()
                        browserInstance?.close()
                    } else {
                        page?.close()
                    }
                } catch (_: Exception) {
                    // ignore
                }
                page = null
                context = null
                browserInstance = null
                ownsContext = true
                log.add("[Browser] Closed")
            }
        }
    }

    fun isActive(): Boolean = page != null

    /**
     * Đưa cookie browser (cf_clearance, __cf_bm...) về CookiesUtils — request OkHttp sau
     * đó pass Cloudflare luôn, không phải spin Chromium mỗi request (fetch cả trăm chương).
     * ponytail: filter đơn giản theo host suffix; bỏ qua path/expiry nếu CF đổi chính sách.
     */
    private fun syncCookies() {
        try {
            val pageUrl = page?.url() ?: return
            if (pageUrl == "about:blank") return
            val host = java.net.URI(pageUrl).host ?: return
            val header =
                (context?.cookies() ?: return)
                    .filter { c ->
                        val d = c.domain.removePrefix(".")
                        d == host || host.endsWith(".$d")
                    }.joinToString("; ") { "${it.name}=${it.value}" }
            if (header.isNotEmpty()) {
                CookiesUtils.put(pageUrl, header)
                log.add("[Browser] Synced ${header.length} chars cookies → $host")
            }
            val ua = runCatching { page?.evaluate("() => navigator.userAgent")?.toString() }.getOrNull()
            if (!ua.isNullOrBlank()) {
                CookiesUtils.putUserAgent(pageUrl, ua)
            }
        } catch (_: Exception) {
            // Sync cookie best-effort — fail thì flow chính vẫn chạy, request sau tự challenge lại
        }
    }
}

/** DTO serialize cookie — Playwright Cookie là class bên thứ 3, không annotate được. */
@Serializable
private data class CookieDto(
    val name: String = "",
    val value: String = "",
    val domain: String = "",
    val path: String = "",
    val expires: Double = -1.0,
    val httpOnly: Boolean = false,
    val secure: Boolean = false,
    val sameSite: String? = null,
)

private fun com.microsoft.playwright.options.Cookie.toDto() = CookieDto(
    name = name,
    value = value,
    domain = domain,
    path = path,
    expires = expires ?: -1.0,
    httpOnly = httpOnly ?: false,
    secure = secure ?: false,
    sameSite = sameSite?.name,
)

private fun CookieDto.toCookie() = com.microsoft.playwright.options
    .Cookie(name, value)
    .setDomain(domain)
    .setPath(path)
    .setExpires(expires)
    .setHttpOnly(httpOnly)
    .setSecure(secure)
    .setSameSite(
        sameSite?.let {
            runCatching { com.microsoft.playwright.options.SameSiteAttribute.valueOf(it) }.getOrNull()
        },
    )
