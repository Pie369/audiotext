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

function pickWorkingHost(rel) {
    var mirrors = getMirrors();
    for (var i = 0; i < mirrors.length; i++) {
        var r = fetch(mirrors[i] + "/");
        if (r.ok) return mirrors[i];
    }
    return mirrors[0];
}

function sleepMs(ms) {
    try {
        if (typeof sleep === "function") {
            sleep(ms);
            return;
        }
    } catch (e) {}
    try {
        if (typeof java !== "undefined") {
            java.lang.Thread.sleep(ms);
            return;
        }
    } catch (e) {}
    try {
        var end = Date.now() + ms;
        while (Date.now() < end) {}
    } catch (e) {}
}

function execute(url) {
    var rel = pathOf(url);
    var host = pickWorkingHost(rel);
    var target = host + rel;
    var browser;
    try {
        browser = Engine.newBrowser();
    } catch (e) {
        return Response.error("Sáng Tác Việt cần trình duyệt (Chrome/Edge) trên PC để tải chương: " + e);
    }
    if (!browser) {
        return Response.error("Không khởi tạo được trình duyệt cho Sáng Tác Việt (chưa hỗ trợ trên iOS).");
    }
    try {
        var initialDoc = browser.launch(target, 25000);
        if (!initialDoc) {
            return Response.error("Không mở được trình duyệt cho Sáng Tác Việt. Hãy cài Chrome hoặc Edge trên máy tính.");
        }
        // Poll ngoài ngữ cảnh trang (tránh lỗi "Execution context was destroyed" khi STV tự reload để set cookie)
        for (var attempt = 1; attempt <= 15; attempt++) {
            sleepMs(800);
            var doc = browser.html();
            if (!doc) continue;
            var el = doc.select("[id^='cld-']").first();
            if (!el) el = doc.select("#maincontent").first();
            if (!el) continue;
            el.select("script, style, ins, .ads, .spinner-border").remove();
            var txt = el.text().trim();
            if (txt.length > 100 && txt.indexOf("Nhấp vào để tải") === -1 && txt.indexOf("Đang tải nội dung") === -1) {
                return Response.success(el.html());
            }
            if (attempt === 5 && txt.indexOf("Nhấp vào để tải") >= 0) {
                try { browser.callJs("() => { if (typeof gotox === 'function') gotox(); }", 3000); } catch (e) {}
            }
        }
        return Response.error("Hết thời gian chờ nội dung chương trên Sáng Tác Việt (" + host + ").");
    } catch (e) {
        return Response.error("Lỗi tải chương Sáng Tác Việt: " + e);
    } finally {
        try { browser.close(); } catch (e) {}
    }
}
