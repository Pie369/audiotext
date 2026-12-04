package dev.haipham22.leechtext.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReadabilityExtractorTest {
    @Test
    fun extractsCleanArticleAndChaptersAndStripsAds() {
        val html =
            """
            <html>
              <head>
                <title>Truyện Thử Nghiệm</title>
                <meta property="og:title" content="Thế Giới Tiên Hiệp" />
                <meta property="og:image" content="https://example.com/cover.jpg" />
                <meta name="author" content="Tác Giả A" />
              </head>
              <body>
                <nav><a href="/home">Trang chủ</a><a href="/hot">Truyện hot</a></nav>
                <div class="ads">Quảng cáo spam không được lấy</div>
                <article id="chapter-c">
                  <script>alert('bad')</script>
                  <p>Trần Trường Sinh đẩy cánh cửa gỗ bước ra ngoài sân, ánh nắng sớm chiếu qua tán cây xanh rì.</p>
                  <p>Gió nhẹ thổi qua mặt hồ phẳng lặng, mang theo hương sen thoang thoảng khắp tiểu viện yên bình.</p>
                  <p>Đây là một đoạn văn bản dài đủ tiêu chuẩn Readability để chứng minh bộ bóc tách hoạt động chuẩn xác.</p>
                </article>
                <div class="toc">
                  <a href="https://example.com/truyen/chuong-1">Chương 1: Khởi đầu</a>
                  <a href="https://example.com/truyen/chuong-2">Chương 2: Lên đường</a>
                </div>
              </body>
            </html>
            """.trimIndent()

        val res = ReadabilityExtractor.extract(html, "https://example.com/truyen/1")
        assertEquals("Thế Giới Tiên Hiệp", res.title)
        assertEquals("Tác Giả A", res.author)
        assertEquals("https://example.com/cover.jpg", res.cover)
        assertTrue(res.contentHtml.contains("Trần Trường Sinh"))
        assertFalse(res.contentHtml.contains("alert('bad')"))
        assertFalse(res.contentHtml.contains("Quảng cáo spam"))
        assertEquals(2, res.chapterLinks.size)
        assertEquals("Chương 1: Khởi đầu", res.chapterLinks[0].first)
    }

    @Test
    fun fallbackPluginMatchesHostAndContainsScripts() {
        val p = ReadabilityExtractor.createFallbackPlugin("https://blog.example.org/story/123")
        assertTrue(p.name?.contains("blog.example.org") == true)
        assertFalse(p.detailGetter.isNullOrBlank())
        assertFalse(p.tocGetter.isNullOrBlank())
        assertFalse(p.chapGetter.isNullOrBlank())
    }
}
