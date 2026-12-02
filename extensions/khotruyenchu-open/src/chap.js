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

function getMirrors() {
    var primary = getHost();
    var all = [primary, "https://khotruyenchu.fun", "https://khotruyenchu.com"];
    var out = [], seen = {};
    for (var i = 0; i < all.length; i++) {
        var u = all[i].replace(/\/+$/, "");
        if (!seen[u]) { seen[u] = true; out.push(u); }
    }
    return out;
}

function pathOf(u) {
    if (!u) return "/";
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, "") || "/";
    return u.indexOf("/") === 0 ? u : "/" + u;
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
    if (!res) return Response.error("Không tải được chương từ Kho Truyện Chữ (HTTP " + lastStatus + ").");
    var doc = res.html();
    var content = doc.select(".entry-content").first();
    if (!content) content = doc.select(".chapter-content, #chapter-content, article .content, .reading-content").first();
    if (!content) return Response.error("Không tìm thấy nội dung chương trên Kho Truyện Chữ (" + host + ").");
    content.select("script, style, ins, .ads, .chapter-end, .reading-tools-bar").remove();
    var html = content.html();
    // Dọn script/style/toolbar bằng regex để sạch cả trên iOS QuickJS (nơi .remove() không mutate DOM)
    html = html
        .replace(/<script[\s\S]*?<\/script>/gi, "")
        .replace(/<style[\s\S]*?<\/style>/gi, "")
        .replace(/<div[^>]+class="[^"]*(?:chapter-end|reading-tools-bar|ads)[^"]*"[\s\S]*?<\/div>/gi, "");
    return Response.success(html);
}
