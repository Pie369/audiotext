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
    var list = [];
    var items = doc.select("ul.chapter-list li.chapter-item a");
    for (var i = 0; i < items.size(); i++) {
        var a = items.get(i);
        var href = a.attr("href");
        var title = a.text().trim();
        if (href && title) {
            list.push({
                name: title,
                url: normalizeToHost(href),
                host: host
            });
        }
    }
    return Response.success(list);
}
