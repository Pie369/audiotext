function getHost() {
    var h = "";
    try { if (typeof BASE_HOST !== "undefined" && BASE_HOST) h = String(BASE_HOST); } catch (e) {}
    if (!h) { try { if (typeof localConfig !== "undefined") h = localConfig.getItem("BASE_HOST") || ""; } catch (e) {} }
    if (!h) { try { if (typeof BASE_URL !== "undefined" && BASE_URL) h = String(BASE_URL); } catch (e) {} }
    if (!h) h = "https://khotruyenchu.fun";
    h = h.trim().replace(/\/+$/, "");
    if (h.indexOf("http") !== 0) h = "https://" + h;
    return h;
}

function normalizeToHost(u) {
    var host = getHost();
    if (!u) return host;
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, host);
    return host + (u.indexOf("/") === 0 ? u : "/" + u);
}

function execute(url) {
    var host = getHost();
    var target = normalizeToHost(url);
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();
    // Nếu user dán nhầm link 1 chương → tự tìm link trang chính truyện trong breadcrumb
    if (!doc.select("h1.truyen-title").first()) {
        var storyLink = doc.select("a[href*='/truyen/']").first();
        if (storyLink) {
            target = normalizeToHost(storyLink.attr("href"));
            res = fetch(target);
            if (!res.ok) return null;
            doc = res.html();
        }
    }
    var name = doc.select("h1.truyen-title").text().trim();
    if (!name) name = doc.select("meta[property='og:title']").attr("content").replace(/\s*Archives.*$/i, "").trim();
    var cover = doc.select(".truyen-cover img").attr("src") || doc.select("meta[property='og:image']").attr("content") || "";
    var author = doc.select(".truyen-meta a[href*='/tac-gia/']").text().trim() || "Đang cập nhật";
    var desc = doc.select(".truyen-desc").html() || "";
    var metaText = doc.select(".truyen-meta").text();
    var ongoing = metaText.indexOf("Hoàn") === -1;
    return Response.success({
        name: name,
        cover: cover,
        author: author,
        description: desc,
        detail: metaText,
        host: host,
        ongoing: ongoing
    });
}
