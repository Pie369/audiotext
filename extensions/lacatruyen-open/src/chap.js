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

function getMirrors() {
    var primary = getHost();
    var all = [primary, "https://lacatruyen.email", "https://lacatruyen.live", "https://lacatruyen.homes", "https://lacatruyen.vip"];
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
    var res = null, host = mirrors[0], target = host + rel, lastStatus = 0;
    for (var m = 0; m < mirrors.length; m++) {
        var candidate = mirrors[m];
        var r = fetch(candidate + rel, { headers: { "Referer": candidate + "/" } });
        if (r.ok) { res = r; host = candidate; target = candidate + rel; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không tải được chương từ La Cà Truyện (HTTP " + lastStatus + ").");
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

    // Cách 2 (fallback trên PC): dùng trình duyệt render nếu trang đổi cấu trúc
    var browser = null;
    try {
        browser = Engine.newBrowser();
        if (!browser) return Response.error("Không lấy được nội dung chương trên La Cà Truyện.");
        browser.launch(target, 20000);
        browser.callJs("new Promise(r => setTimeout(r, 3500))", 6000);
        var bdoc = browser.html();
        var el = bdoc && bdoc.select(".chapter-content, #chapter-content, article, main").first();
        if (!el) return Response.error("Không tìm thấy nội dung chương trên La Cà Truyện.");
        el.select("script, style, nav, header, footer, button").remove();
        return Response.success(el.html());
    } catch (e) {
        return Response.error("Không tải được nội dung chương trên La Cà Truyện: " + e);
    } finally {
        if (browser) { try { browser.close(); } catch (e) {} }
    }
}
