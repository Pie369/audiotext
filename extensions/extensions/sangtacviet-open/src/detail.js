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
    // SangTacViet bắt buộc có dấu / cuối URL /truyen/{host}/1/{id}/, thiếu sẽ báo "URL không tồn tại!"
    var target = normalizeToHost(url).replace(/\/+$/, "") + "/";
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();
    var name = doc.select("#book_name2").text().trim() || doc.select("h1").text().trim();
    var cover = doc.select("#thumb-prop").attr("src") || doc.select("meta[property='og:image']").attr("content") || "";
    if (cover.indexOf("//") === 0) cover = "https:" + cover;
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
