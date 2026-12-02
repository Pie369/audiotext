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

function execute(key, page) {
    var host = getHost();
    var p = page && page !== "1" ? "/page/" + page + "/" : "/";
    var res = fetch(host + p + "?s=" + encodeURIComponent(key));
    if (!res.ok) return null;
    var doc = res.html();
    var list = [];
    var seen = {};
    // Trường hợp redirect thẳng sang trang chi tiết 1 truyện
    var singleTitle = doc.select("h1.truyen-title").first();
    if (singleTitle) {
        var canonical = doc.select("link[rel=canonical]").attr("href") || doc.select("meta[property='og:url']").attr("content");
        var cover = doc.select(".truyen-cover img").attr("src") || doc.select("meta[property='og:image']").attr("content");
        if (canonical) {
            list.push({
                name: singleTitle.text().trim(),
                link: normalizeToHost(canonical),
                cover: cover || "",
                description: doc.select(".truyen-desc").text().trim(),
                host: host
            });
            return Response.success(list, "");
        }
    }
    var links = doc.select("a[href*='/truyen/']");
    for (var i = 0; i < links.size(); i++) {
        var a = links.get(i);
        var href = a.attr("href");
        if (!href) continue;
        var clean = href.replace(/\/+$/, "");
        if (seen[clean]) continue;
        var name = a.text().trim();
        if (!name || name.length < 2) continue;
        seen[clean] = true;
        var parent = a.parent();
        var cover = a.select("img").attr("src") || (parent ? parent.select("img").attr("src") : "");
        list.push({
            name: name,
            link: normalizeToHost(href),
            cover: cover || "",
            description: "",
            host: host
        });
    }
    return Response.success(list, "");
}
