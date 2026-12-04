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
    var target = normalizeToHost(url).replace(/\/+$/, "");
    var res = fetch(target + "/");
    if (!res.ok) return null;
    var doc = res.html();
    // Nếu là link chương → tự chuyển sang trang truyện
    if (!doc.select("ul.chapter-list").first()) {
        var storyLink = doc.select("a[href*='/truyen/']").first();
        if (storyLink) {
            target = normalizeToHost(storyLink.attr("href")).replace(/\/+$/, "");
            res = fetch(target + "/");
            if (!res.ok) return null;
            doc = res.html();
        }
    }
    var lastPage = 1;
    var pageEls = doc.select("a.page-numbers");
    for (var i = 0; i < pageEls.size(); i++) {
        var n = parseInt(pageEls.get(i).text().trim(), 10);
        if (!isNaN(n) && n > lastPage) lastPage = n;
    }
    var pages = [];
    for (var p = 1; p <= lastPage; p++) {
        pages.push(p === 1 ? target + "/" : target + "/page/" + p + "/");
    }
    return Response.success(pages);
}
