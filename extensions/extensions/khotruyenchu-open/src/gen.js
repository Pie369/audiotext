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

function execute(url, page) {
    var host = getHost();
    var target = normalizeToHost(url || host + "/");
    if (page && page !== "1") {
        target = target.replace(/\/+$/, "") + "/page/" + page + "/";
    }
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();
    var list = [];
    var seen = {};
    var links = doc.select("a[href*='/truyen/']");
    for (var i = 0; i < links.size(); i++) {
        var a = links.get(i);
        var href = a.attr("href");
        if (!href || href.indexOf("/truyen/") === -1) continue;
        var clean = href.replace(/\/+$/, "");
        if (seen[clean]) continue;
        var name = a.text().trim();
        if (!name) name = a.select("img").attr("alt").trim();
        if (!name || name.length < 2) continue;
        seen[clean] = true;
        var parent = a.parent();
        var cover = a.select("img").attr("src");
        if (!cover && parent) cover = parent.select("img").attr("src");
        if (cover && cover.indexOf("http") !== 0) cover = host + cover;
        list.push({
            name: name,
            link: normalizeToHost(href),
            cover: cover || "",
            description: "",
            host: host
        });
    }
    var next = "";
    var nextEl = doc.select("a.next.page-numbers").first();
    if (nextEl) {
        var m = nextEl.attr("href").match(/\/page\/(\d+)/);
        if (m) next = m[1];
    }
    return Response.success(list, next);
}
