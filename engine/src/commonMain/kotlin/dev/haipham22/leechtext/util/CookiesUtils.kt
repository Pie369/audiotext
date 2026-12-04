package dev.haipham22.leechtext.util

/**
 * Cookie store in-memory (port từ util/CookiesUtils.java; key = host của URL).
 * P1: persist cookies ra file như bản gốc nếu cần.
 * ponytail: plain map không lock — race tệ nhất mất 1 cookie write, đủ cho Use case fetch.
 */
object CookiesUtils {
    private val COOKIES = HashMap<String, String>()
    private val USER_AGENTS = HashMap<String, String>()

    // Host = phần giữa "//" và ký tự /?# đầu tiên — URL không slash cuối (vd "https://host") vẫn parse
    private val HOST_REGEX = Regex("https?://([^/?#]+)")

    fun getCookies(url: String): String? = monitorLock(this) { parseKey(url)?.let { COOKIES[it] } }

    fun getUserAgent(url: String): String? = monitorLock(this) { parseKey(url)?.let { USER_AGENTS[it] } }

    fun putUserAgent(
        url: String,
        userAgent: String,
    ) {
        val clean = userAgent.trim()
        if (clean.isEmpty()) return
        monitorLock(this) {
            parseKey(url)?.let { USER_AGENTS[it] = clean }
        }
    }

    fun put(
        url: String,
        cookies: String,
    ) {
        monitorLock(this) {
            val host = parseKey(url) ?: return@monitorLock
            val merged = LinkedHashMap<String, String>()
            COOKIES[host]?.let { parseCookiePairs(it, merged) }
            parseCookiePairs(cookies, merged)
            if (merged.isNotEmpty()) {
                COOKIES[host] = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }
        }
    }

    fun remove(url: String) {
        monitorLock(this) { parseKey(url)?.let { COOKIES.remove(it) } }
    }

    private fun parseCookiePairs(
        raw: String,
        target: MutableMap<String, String>,
    ) {
        for (part in raw.split(';')) {
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) continue
            val name = trimmed.substring(0, eq).trim()
            val value = trimmed.substring(eq + 1).trim()
            if (name.lowercase() in COOKIE_ATTRIBUTES) continue
            target[name] = value
        }
    }

    private val COOKIE_ATTRIBUTES =
        setOf("path", "domain", "expires", "max-age", "samesite", "secure", "httponly", "priority")

    private fun parseKey(url: String): String? = HOST_REGEX.find(url)?.groupValues?.get(1)
}
