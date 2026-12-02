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

function getMirrors() {
    var primary = getHost();
    var all = [primary, "https://sangtacviet.com", "https://sangtacviet.pro", "https://sangtacviet.xyz"];
    var out = [], seen = {};
    for (var i = 0; i < all.length; i++) {
        var u = all[i].replace(/\/+$/, "");
        if (!seen[u]) { seen[u] = true; out.push(u); }
    }
    return out;
}

function pathOf(u, fallbackPath) {
    if (!u) return fallbackPath;
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, "") || fallbackPath;
    return u.indexOf("/") === 0 ? u : "/" + u;
}

function execute(url, page) {
    var mirrors = getMirrors();
    var p = parseInt(page || "1", 10) || 1;
    var rel = pathOf(url, "/io/searchtp/searchBooks?find=&minc=0&sort=update&tag=");
    rel = rel + (rel.indexOf("?") === -1 ? "?" : "&") + "p=" + p;

    var res = null, host = mirrors[0], lastStatus = 0;
    for (var m = 0; m < mirrors.length; m++) {
        var candidate = mirrors[m];
        var r = fetch(candidate + rel, {
            headers: {
                "Referer": candidate + "/",
                "X-Requested-With": "XMLHttpRequest"
            }
        });
        if (r.ok) { res = r; host = candidate; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không kết nối được Sáng Tác Việt (HTTP " + lastStatus + "). Hãy đổi tên miền (vd https://sangtacviet.pro) trong Cài đặt nguồn.");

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
        var link = (href.indexOf("http") === 0 ? href.replace(/^https?:\/\/[^\/]+/i, host) : host + (href.indexOf("/") === 0 ? href : "/" + href)).replace(/\/+$/, "") + "/";
        list.push({
            name: name,
            link: link,
            cover: cover,
            description: a.select(".searchbookauthor").text().trim(),
            host: host
        });
    }
    var next = list.length >= 10 ? String(p + 1) : "";
    return Response.success(list, next);
}
