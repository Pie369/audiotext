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
    var target = normalizeToHost(url);
    var browser = Engine.newBrowser();
    try {
        browser.launch(target, 20000);
        // Đợi nội dung chương nạp vào #maincontent / .contentbox
        browser.callJs("new Promise(r => setTimeout(r, 3500))", 6000);
        var doc = browser.html();
        var el = doc.select("#maincontent .contentbox, #maincontent, .contentbox").first();
        if (!el) return null;
        el.select("script, style, ins, .ads, i[t]").remove();
        return Response.success(el.html());
    } finally {
        browser.close();
    }
}
