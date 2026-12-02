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
    var target = normalizeToHost(url);
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();

    // Cách 1 (nhanh, thuần HTTP, chạy tốt cả Windows & iOS): lấy nội dung đã giải mã sẵn từ __NEXT_DATA__.props.pageProps.previewHtml
    var nextEl = doc.select("script#__NEXT_DATA__").first();
    if (nextEl) {
        try {
            var nd = JSON.parse(nextEl.html());
            var pp = nd && nd.props && nd.props.pageProps;
            if (pp && pp.previewHtml && String(pp.previewHtml).trim().length > 40) {
                return Response.success(String(pp.previewHtml));
            }
        } catch (e) {}
    }

    // Cách 2 (fallback): dùng trình duyệt render nếu trang đổi cấu trúc
    var browser = Engine.newBrowser();
    try {
        browser.launch(target, 20000);
        browser.callJs("new Promise(r => setTimeout(r, 3500))", 6000);
        var bdoc = browser.html();
        var el = bdoc.select(".chapter-content, #chapter-content, article, main").first();
        if (!el) return null;
        el.select("script, style, nav, header, footer, button").remove();
        return Response.success(el.html());
    } finally {
        browser.close();
    }
}
