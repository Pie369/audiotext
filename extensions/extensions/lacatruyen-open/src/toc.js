function getHost() {
    var h = "";
    try { if (typeof BASE_HOST !== "undefined" && BASE_HOST) h = String(BASE_HOST); } catch (e) {}
    if (!h) { try { if (typeof localConfig !== "undefined") h = localConfig.getItem("BASE_HOST") || ""; } catch (e) {} }
    if (!h) { try { if (typeof BASE_URL !== "undefined" && BASE_URL) h = String(BASE_URL); } catch (e) {} }
    if (!h) h = "https://lacatruyen.email";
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
    var browser = Engine.newBrowser();
    try {
        browser.launch(target, 20000);
        // Đợi danh sách chương render client-side
        browser.callJs("new Promise(r => setTimeout(r, 3000))", 5000);
        var doc = browser.html();
        var list = [];
        var seen = {};
        var links = doc.select("a[href*='/chapter/']");
        for (var i = 0; i < links.size(); i++) {
            var a = links.get(i);
            var href = a.attr("href");
            var name = a.text().trim();
            if (!href || !name || seen[href]) continue;
            seen[href] = true;
            list.push({
                name: name,
                url: normalizeToHost(href),
                host: host
            });
        }
        return Response.success(list);
    } finally {
        browser.close();
    }
}
