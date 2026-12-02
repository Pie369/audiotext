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

function pathOf(u) {
    if (!u) return "/";
    var p = u.indexOf("http") === 0 ? u.replace(/^https?:\/\/[^\/]+/i, "") : (u.indexOf("/") === 0 ? u : "/" + u);
    return p.replace(/\/+$/, "") + "/";
}

function execute(url) {
    var mirrors = getMirrors();
    var rel = pathOf(url);
    var res = null, host = mirrors[0], lastStatus = 0;
    for (var m = 0; m < mirrors.length; m++) {
        var candidate = mirrors[m];
        var r = fetch(candidate + rel, { headers: { "Referer": candidate + "/" } });
        if (r.ok) { res = r; host = candidate; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không tải được thông tin truyện trên Sáng Tác Việt (HTTP " + lastStatus + ").");
    var doc = res.html();
    var name = doc.select("#book_name2").text().trim() || doc.select("h1").text().trim();
    var cover = doc.select("#thumb-prop").attr("src") || doc.select("meta[property='og:image']").attr("content") || "";
    if (cover.indexOf("//") === 0) cover = "https:" + cover;
    else if (cover && cover.indexOf("http") !== 0) cover = host + cover;
    var author = doc.select("h2").first() ? doc.select("h2").first().text().trim() : "Đang cập nhật";
    var desc = doc.select("#book-sumary").html() || "";
    var statusText = doc.select("#bookstatus").text();
    return Response.success({
        name: name,
        cover: cover,
        author: author,
        description: desc,
        detail: statusText,
        host: host,
        ongoing: statusText.indexOf("Hoàn") === -1
    });
}
