package dev.haipham22.leechtext.plugin

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.util.parseBaseUrl
import dev.haipham22.leechtext.util.parseHost

/** Kết quả bóc tách tự động theo thuật toán Readability cho trang web bất kỳ chưa có extension. */
data class ReadabilityResult(
    val title: String,
    val author: String,
    val cover: String,
    val description: String,
    val contentHtml: String,
    val chapterLinks: List<Pair<String, String>>,
)

/**
 * Bộ bóc tách nội dung tự động (Readability mode) — KMP common (Windows & iOS).
 * Hoạt động làm phương án dự phòng khi người dùng mở/dán một đường link web chưa có extension vBook tương ứng.
 */
object ReadabilityExtractor {
    private const val NOISE_SELECTORS =
        "script, style, noscript, iframe, svg, canvas, form, button, input, select, textarea, " +
            "nav, header, footer, aside, .ads, .ad, .advertisement, .adsbygoogle, .banner, " +
            ".comment, .comments, #comments, .sidebar, #sidebar, .menu, .navigation, .breadcrumb, " +
            ".share, .social, .related, .recommend, .popup, .modal, .cookie, [aria-hidden='true']"

    private val CHAPTER_URL_HINTS =
        listOf("/chuong", "/chapter", "/chap-", "/tap-", "chuong-", "chapter-", "chương ", "chapter ")

    /** Bóc tách trực tiếp HTML thành [ReadabilityResult] (dùng cho test & đọc nhanh). */
    fun extract(
        html: String,
        url: String,
    ): ReadabilityResult {
        val doc = Ksoup.parse(html, url)
        val title =
            doc.select("meta[property='og:title']").attr("content").trim()
                .ifEmpty { doc.select("h1").first()?.text()?.trim().orEmpty() }
                .ifEmpty { doc.title().trim() }
                .ifEmpty { parseHost(url) ?: "Trang web" }
        val cover = doc.select("meta[property='og:image']").attr("content").trim()
        val author =
            doc.select("meta[name='author']").attr("content").trim()
                .ifEmpty { doc.select("[rel='author'], .author, .tac-gia, [itemprop='author']").first()?.text()?.trim().orEmpty() }
                .ifEmpty { parseHost(url) ?: "" }
        val description =
            doc.select("meta[property='og:description']").attr("content").trim()
                .ifEmpty { doc.select("meta[name='description']").attr("content").trim() }

        // Thu thập danh sách link chương (nếu trang là mục lục truyện) trước khi loại bỏ khối điều hướng
        val seenUrls = LinkedHashSet<String>()
        val chapters = ArrayList<Pair<String, String>>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("abs:href").trim().ifEmpty { a.attr("href").trim() }
            val text = a.text().trim()
            if (href.isEmpty() || text.length < 2 || href.startsWith("javascript:") || href.startsWith("#")) continue
            val lowerHref = href.lowercase()
            val lowerText = text.lowercase()
            val looksLikeChapter =
                CHAPTER_URL_HINTS.any { lowerHref.contains(it) || lowerText.contains(it) }
            if (looksLikeChapter && seenUrls.add(href)) {
                chapters.add(text to href)
            }
        }

        // Loại bỏ thành phần nhiễu rồi chấm điểm khối chứa văn bản chính (Readability scoring)
        doc.select(NOISE_SELECTORS).remove()
        val best = findBestContentElement(doc.body())
        val contentHtml = best?.html()?.trim().orEmpty()

        return ReadabilityResult(
            title = title,
            author = author,
            cover = cover,
            description = description,
            contentHtml = contentHtml,
            chapterLinks = chapters,
        )
    }

    private fun findBestContentElement(root: Element?): Element? {
        if (root == null) return null
        val prioritySelectors =
            listOf(
                "#chapter-c",
                ".chapter-c",
                ".chapter-content",
                "#chapter-content",
                ".reading-content",
                ".entry-content",
                ".post-content",
                ".article-content",
                "article",
                "main",
                "[role='main']",
            )
        for (sel in prioritySelectors) {
            val el = root.select(sel).first()
            if (el != null && el.text().trim().length >= 200) return el
        }

        var bestEl: Element? = null
        var bestScore = 0.0
        for (cand in root.select("div, section, article, main, td")) {
            val text = cand.text().trim()
            if (text.length < 120) continue
            val linkTextLen = cand.select("a").sumOf { it.text().length }
            val linkDensity = linkTextLen.toDouble() / text.length.coerceAtLeast(1)
            if (linkDensity > 0.45) continue

            val pCount = cand.select("p").count { it.text().trim().length >= 25 }
            val brCount = cand.select("br").size
            val punctuation = text.count { it == '.' || it == ',' || it == '!' || it == '?' || it == '。' || it == '，' }
            val score = text.length * (1.0 - linkDensity) + pCount * 80.0 + brCount * 20.0 + punctuation * 6.0
            if (score > bestScore) {
                bestScore = score
                bestEl = cand
            }
        }
        return bestEl ?: root
    }

    /**
     * Tạo synthetic [PluginEntity] chế độ Readability cho URL bất kỳ chưa có extension.
     * Chạy đồng bộ trên cả Windows (Rhino) và iOS (QuickJS) qua toàn bộ pipeline chuẩn của app.
     */
    fun createFallbackPlugin(url: String): PluginEntity {
        val host = parseHost(url) ?: "web"
        val base = parseBaseUrl(url).ifEmpty { "https://$host" }
        return PluginEntity(
            name = "Readability ($host)",
            author = "Audiotext",
            version = 1.0,
            source = base,
            regex = "(www\\.)?${Regex.escape(host.removePrefix("www."))}/.*",
            describe = "Chế độ tự động bóc tách nội dung (Readability) cho trang chưa có extension",
            language = "vi",
            group = "dich",
            supportUpdate = false,
            checked = true,
            uuid = "readability-fallback-$host",
            detailGetter = DETAIL_JS,
            tocGetter = TOC_JS,
            chapGetter = CHAP_JS,
        )
    }

    private const val DETAIL_JS = """
function execute(url) {
    var res = fetch(url);
    if (!res.ok) return Response.error("Không tải được trang (" + res.status + ")");
    var doc = res.html();
    var name = "";
    try { name = doc.select("meta[property='og:title']").attr("content").trim(); } catch (e) {}
    if (!name) { try { var h1 = doc.select("h1").first(); if (h1) name = h1.text().trim(); } catch (e) {} }
    if (!name) { try { name = doc.title().trim(); } catch (e) {} }
    if (!name) name = url;
    var cover = "";
    try { cover = doc.select("meta[property='og:image']").attr("content").trim(); } catch (e) {}
    var author = "";
    try { author = doc.select("meta[name='author']").attr("content").trim(); } catch (e) {}
    if (!author) { try { var au = doc.select("[rel='author'], .author, .tac-gia").first(); if (au) author = au.text().trim(); } catch (e) {} }
    var desc = "";
    try { desc = doc.select("meta[property='og:description']").attr("content").trim(); } catch (e) {}
    if (!desc) { try { desc = doc.select("meta[name='description']").attr("content").trim(); } catch (e) {} }
    return Response.success({
        name: name,
        cover: cover,
        author: author || "Readability",
        description: desc,
        detail: "Chế độ Readability tự động",
        host: BASE_URL || ""
    });
}
"""

    private const val TOC_JS = """
function execute(url) {
    var res = fetch(url);
    if (!res.ok) return Response.error("Không tải được mục lục (" + res.status + ")");
    var doc = res.html();
    var list = [];
    var seen = {};
    var links = doc.select("a[href]");
    for (var i = 0; i < links.size(); i++) {
        var a = links.get(i);
        var href = a.attr("abs:href") || a.attr("href") || "";
        var text = (a.text() || "").trim();
        if (!href || text.length < 2 || href.indexOf("javascript:") === 0 || href.indexOf("#") === 0) continue;
        var lh = href.toLowerCase();
        var lt = text.toLowerCase();
        var match = lh.indexOf("/chuong") >= 0 || lh.indexOf("/chapter") >= 0 || lh.indexOf("chuong-") >= 0 || lh.indexOf("chapter-") >= 0 || lt.indexOf("chương ") >= 0 || lt.indexOf("chapter ") >= 0;
        if (match && !seen[href]) {
            seen[href] = true;
            list.push({ name: text, url: href, host: BASE_URL || "" });
        }
    }
    if (list.length === 0) {
        var title = "";
        try { var h1 = doc.select("h1").first(); if (h1) title = h1.text().trim(); } catch (e) {}
        if (!title) { try { title = doc.title().trim(); } catch (e) {} }
        list.push({ name: title || "Nội dung chính", url: url, host: BASE_URL || "" });
    }
    return Response.success(list);
}
"""

    private const val CHAP_JS = """
function execute(url) {
    var res = fetch(url);
    if (!res.ok) return Response.error("Không tải được nội dung (" + res.status + ")");
    var doc = res.html();
    doc.select("script, style, noscript, iframe, svg, form, button, nav, header, footer, aside, .ads, .ad, .advertisement, .comment, .comments, #comments, .sidebar, #sidebar, .menu, .navigation, .share, .social, .related").remove();
    var priority = ["#chapter-c", ".chapter-c", ".chapter-content", "#chapter-content", ".reading-content", ".entry-content", ".post-content", ".article-content", "article", "main", "[role='main']"];
    for (var i = 0; i < priority.length; i++) {
        var el = doc.select(priority[i]).first();
        if (el && (el.text() || "").trim().length >= 200) {
            return Response.success(el.html());
        }
    }
    var bestHtml = "";
    var bestScore = 0;
    var cands = doc.select("div, section, article, main");
    for (var j = 0; j < cands.size(); j++) {
        var c = cands.get(j);
        var txt = (c.text() || "").trim();
        if (txt.length < 120) continue;
        var aTextLen = (c.select("a").text() || "").length;
        var density = aTextLen / Math.max(1, txt.length);
        if (density > 0.45) continue;
        var score = txt.length * (1 - density) + c.select("p").size() * 60 + c.select("br").size() * 15;
        if (score > bestScore) {
            bestScore = score;
            bestHtml = c.html();
        }
    }
    if (bestHtml) return Response.success(bestHtml);
    var body = doc.select("body").first();
    return body ? Response.success(body.html()) : Response.error("Không bóc tách được nội dung từ trang web này");
}
"""
}
