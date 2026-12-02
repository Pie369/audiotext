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

function execute(url) {
    var host = getHost();
    var target = normalizeToHost(url);
    var m = target.match(/\/truyen\/([^\/]+)\/\d+\/([^\/]+)/);
    if (!m) return Response.error("URL Sáng Tác Việt không hợp lệ");
    var sourceHost = m[1];
    var bookId = m[2];
    var apiUrl = host + "/index.php?ngmar=chapterlist&h=" + encodeURIComponent(sourceHost) + "&bookid=" + encodeURIComponent(bookId) + "&sajax=getchapterlist";
    var res = fetch(apiUrl, { headers: { "Referer": target } });
    if (!res.ok) return null;
    var json = res.json();
    if (!json || !json.data) return Response.success([]);
    var raw = String(json.data);
    var entries = raw.split("-//-");
    var list = [];
    for (var i = 0; i < entries.length; i++) {
        var parts = entries[i].split("-/-");
        if (parts.length < 3) continue;
        var cid = parts[1].trim();
        var cname = parts.slice(2).join("-/-").trim();
        if (!cid) continue;
        list.push({
            name: cname || ("Chương " + (i + 1)),
            url: host + "/truyen/" + sourceHost + "/1/" + bookId + "/" + cid + "/",
            host: host
        });
    }
    return Response.success(list);
}
