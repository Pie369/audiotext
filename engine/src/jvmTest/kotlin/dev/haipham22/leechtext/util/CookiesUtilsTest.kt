package dev.haipham22.leechtext.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

private const val SESSION_COOKIE = "session=abc"

/** Host parse mọi dạng URL — không slash cuối từng gây NPE Map.get(null) ở testSite. */
class CookiesUtilsTest {
    @Test
    fun parseHostNoTrailingSlash() {
        CookiesUtils.remove("https://truyenfull.live")
        // URL này từng throw "Cannot invoke Object.hashCode() because key is null"
        CookiesUtils.put("https://truyenfull.live", SESSION_COOKIE)
        assertNotNull(CookiesUtils.getCookies("https://truyenfull.live"))
        assertEquals(SESSION_COOKIE, CookiesUtils.getCookies("https://truyenfull.live/thu-tien"))
        assertEquals(SESSION_COOKIE, CookiesUtils.getCookies("https://truyenfull.live?q=1"))
    }

    @Test
    fun differentHostIsolated() {
        CookiesUtils.remove("https://truyenfull.live")
        CookiesUtils.remove("https://bachngocsach.cc")
        CookiesUtils.put("https://truyenfull.live/", "a=1")
        CookiesUtils.put("https://bachngocsach.cc", "b=2")
        assertEquals("a=1", CookiesUtils.getCookies("https://truyenfull.live/abc"))
        assertEquals("b=2", CookiesUtils.getCookies("https://bachngocsach.cc/"))
    }

    @Test
    fun mergesCookiesByNameWithoutClobberingSession() {
        CookiesUtils.remove("https://truyenvn.my")
        CookiesUtils.put("https://truyenvn.my/a", "XSRF-TOKEN=tok1; laravel_session=sess1")
        CookiesUtils.put("https://truyenvn.my/b", "__cf_bm=cf1; XSRF-TOKEN=tok2")
        val merged = CookiesUtils.getCookies("https://truyenvn.my/c")
        assertEquals("XSRF-TOKEN=tok2; laravel_session=sess1; __cf_bm=cf1", merged)
    }
}
