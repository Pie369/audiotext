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

function execute(url) {
    var m = String(url || "").match(/\/truyen\/([^\/]+)\/(\d+)\/([^\/]+)/);
    if (!m) return Response.error("URL Sáng Tác Việt không hợp lệ");
    var sourceHost = m[1];
    var bookType = m[2] || "1";
    var bookId = m[3];
    var apiPath = "/index.php?ngmar=chapterlist&h=" + encodeURIComponent(sourceHost) + "&bookid=" + encodeURIComponent(bookId) + "&sajax=getchapterlist";

    var mirrors = getMirrors();
    var res = null, host = mirrors[0], lastStatus = 0;
    for (var k = 0; k < mirrors.length; k++) {
        var candidate = mirrors[k];
        var ref = candidate + "/truyen/" + sourceHost + "/" + bookType + "/" + bookId + "/";
        var r = fetch(candidate + apiPath, {
            headers: {
                "Referer": ref,
                "X-Requested-With": "XMLHttpRequest"
            }
        });
        if (r.ok) { res = r; host = candidate; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không tải được danh sách chương Sáng Tác Việt (HTTP " + lastStatus + ").");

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
            url: host + "/truyen/" + sourceHost + "/" + bookType + "/" + bookId + "/" + cid + "/",
            host: host
        });
    }
    return Response.success(list);
}
