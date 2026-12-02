package dev.haipham22.leechtext.ui.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderMediaViewsTest {
    @Test
    fun extractVideoStreamsParsesHeadersAndAttributes() {
        val html =
            """
            <video data-title="Server HD" data-type="m3u8" data-referer="https://embed.test/" data-ua="Mozilla/5.0" src="https://cdn.test/ep1.m3u8?a=1&amp;b=2"></video>
            <video data-title="Embed (Gốc)" data-type="embed" src="https://embed.test/watch/1"></video>
            """.trimIndent()

        val streams = extractVideoStreams(html)
        assertEquals(2, streams.size)
        assertEquals("Server HD", streams[0].title)
        assertEquals("m3u8", streams[0].type)
        assertEquals("https://cdn.test/ep1.m3u8?a=1&b=2", streams[0].url)
        assertEquals("https://embed.test/", streams[0].referer)
        assertEquals("Mozilla/5.0", streams[0].userAgent)
        assertEquals("Embed (Gốc)", streams[1].title)
        assertNull(streams[1].referer)
    }

    @Test
    fun extractVideoStreamsSupportsHlsDataUri() {
        val uri = "data:application/x-mpegURL;base64,I0VYVE0zVQ=="
        val streams = extractVideoStreams(uri)
        assertEquals(1, streams.size)
        assertEquals("m3u8", streams[0].type)
        assertEquals(uri, streams[0].url)
    }

    @Test
    fun detectChapterMediaKindHandlesVideoComicAndNovel() {
        assertEquals(
            ChapterMediaKind.VIDEO,
            detectChapterMediaKind("""<video src="https://cdn.test/a.m3u8"></video>""", null),
        )
        assertEquals(
            ChapterMediaKind.VIDEO,
            detectChapterMediaKind("", "video"),
        )
        assertEquals(
            ChapterMediaKind.COMIC,
            detectChapterMediaKind("""<img src="https://img.test/1.jpg" />""", "truyentranh"),
        )
        assertEquals(
            ChapterMediaKind.COMIC,
            detectChapterMediaKind("""<img src="https://img.test/1.jpg" /><img src="https://img.test/2.jpg" />""", null),
        )
        assertEquals(
            ChapterMediaKind.NOVEL,
            detectChapterMediaKind("<p>Nội dung chương truyện chữ</p>", "truyenchu"),
        )
    }

    @Test
    fun extractComicImageUrlsPreservesNoReferrerFragmentAndNormalizesProtocol() {
        val html =
            """
            <img src="//cdn.test/p1.jpg" />
            <img src="https://imggo.net/p2.jpg#referrerpolicy=no-referrer" />
            """.trimIndent()

        val urls = extractComicImageUrls(html)
        assertEquals(
            listOf(
                "https://cdn.test/p1.jpg",
                "https://imggo.net/p2.jpg#referrerpolicy=no-referrer",
            ),
            urls,
        )
    }

    @Test
    fun originRefererForExtractsSchemeAndHost() {
        assertEquals("https://truyenvn.my/", originRefererFor("https://truyenvn.my/truyen-tranh/abc"))
        assertNull(originRefererFor("not-a-url"))
        assertNull(originRefererFor(null))
    }
}
