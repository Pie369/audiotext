function getHost() {
    var h = "";
    try { if (typeof BASE_HOST !== "undefined" && BASE_HOST) h = String(BASE_HOST); } catch (e) {}
    if (!h) { try { if (typeof localConfig !== "undefined") h = localConfig.getItem("BASE_HOST") || ""; } catch (e) {} }
    if (!h) { try { if (typeof BASE_URL !== "undefined" && BASE_URL) h = String(BASE_URL); } catch (e) {} }
    if (!h) h = "https://sangtacviet.com";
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

function execute(url, page) {
    var host = getHost();
    var p = parseInt(page || "1", 10) || 1;
    var target = normalizeToHost(url || host + "/io/searchtp/searchBooks?find=&minc=0&sort=update&tag=");
    target = target + (target.indexOf("?") === -1 ? "?" : "&") + "p=" + p;
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();
    var list = [];
    var seen = {};
    var items = doc.select("a.booksearch, a[href*='/truyen/']");
    for (var i = 0; i < items.size(); i++) {
        var a = items.get(i);
        var href = a.attr("href");
        if (!href || !href.match(/\/truyen\/[^\/]+\/\d+\/[^\/]+/)) continue;
        var clean = href.replace(/\/+$/, "");
        if (seen[clean]) continue;
        var name = a.select(".searchbooktitle, b, h3, h4").text().trim() || a.text().trim();
        if (!name || name.length < 2) continue;
        seen[clean] = true;
        var cover = a.select("img").attr("src") || a.select("img").attr("data-src") || "";
        if (cover.indexOf("//") === 0) cover = "https:" + cover;
        else if (cover && cover.indexOf("http") !== 0) cover = host + cover;
        list.push({
            name: name,
            link: normalizeToHost(href).replace(/\/+$/, "") + "/",
            cover: cover,
            description: a.select(".searchbookauthor").text().trim(),
            host: host
        });
    }
    var next = list.length >= 10 ? String(p + 1) : "";
    return Response.success(list, next);
}
