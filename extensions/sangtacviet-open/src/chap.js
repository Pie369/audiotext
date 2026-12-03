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

function getCookie() {
    var c = "";
    try { if (typeof COOKIE !== "undefined" && COOKIE) c = String(COOKIE); } catch (e) {}
    if (!c) { try { if (typeof localConfig !== "undefined") c = localConfig.getItem("COOKIE") || ""; } catch (e) {} }
    if (!c) return "";
    c = c.replace(/[\r\n]+/g, " ").trim();
    if ((c.charAt(0) === '"' && c.charAt(c.length - 1) === '"') || (c.charAt(0) === "'" && c.charAt(c.length - 1) === "'")) {
        c = c.substring(1, c.length - 1).trim();
    }
    c = c.replace(/^cookie:\s*/i, "").trim();
    return c;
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

function pickWorkingHost() {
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

function extractChapter(doc) {
    if (!doc) return null;
    var el = doc.select("[id^='cld-']").first();
    var isCld = !!el;
    if (!el) el = doc.select("#maincontent").first();
    if (!el) return null;
    el.select("script, style, ins, .ads, .spinner-border").remove();
    var txt = el.text().trim();
    if (
        txt.length > 80 &&
        txt.indexOf("Nhấp vào để tải") === -1 &&
        txt.indexOf("Đang tải nội dung") === -1
    ) {
        var html = el.html();
        html = html.replace(/<script[\s\S]*?<\/script>/gi, "").replace(/<style[\s\S]*?<\/style>/gi, "");
        return { html: html, isCld: isCld };
    }
    return null;
}

function inspectPageState(browser) {
    try {
        var raw = browser.callJs(
            "() => { var cap = document.querySelector('#captcha, iframe[src*=\"recaptcha\"], iframe[src*=\"turnstile\"], .g-recaptcha, .cf-turnstile'); var hasCap = !!(cap && (cap.offsetParent !== null || (cap.innerText || '').trim().length > 0)); if (!hasCap) { var bt = (document.body && document.body.innerText) || ''; if ((bt.indexOf('Captcha') !== -1 || bt.indexOf('mã xác nhận') !== -1 || bt.indexOf('Mã xác thực') !== -1) && bt.indexOf('Xác thực') !== -1) hasCap = true; } var code = ''; var err = ''; if (window.chapterfetcher && chapterfetcher.readyState === 4 && chapterfetcher.responseText) { try { var j = JSON.parse(chapterfetcher.responseText); code = j.code != null ? String(j.code) : ''; err = String(j.err || j.info || ''); } catch(e) {} } return JSON.stringify({captcha: hasCap, code: code, err: err}); }",
            3000
        );
        if (raw && typeof raw === "string") return JSON.parse(raw);
    } catch (e) {}
    return { captcha: false, code: "", err: "" };
}

function execute(url) {
    var rel = pathOf(url);
    var host = pickWorkingHost();
    var target = host + rel;
    var browser;
    try {
        browser = Engine.newBrowser();
    } catch (e) {
        return Response.error("Sáng Tác Việt cần trình duyệt (Chrome/Edge trên PC hoặc WebView trên iOS) để tải chương: " + e);
    }
    if (!browser) {
        return Response.error("Không khởi tạo được trình duyệt cho Sáng Tác Việt.");
    }
    try {
        var cookie = getCookie();
        if (cookie && typeof browser.setCookies === "function") {
            browser.setCookies(host, cookie);
        }
        var initialDoc = browser.launch(target, 25000);
        if (!initialDoc) {
            var reason = "";
            try { if (typeof browser.lastError === "function") reason = browser.lastError() || ""; } catch (e) {}
            return Response.error("Không mở được trình duyệt cho Sáng Tác Việt" + (reason ? " (" + reason + ")" : ". Hãy cài Chrome hoặc Edge trên máy tính."));
        }
        // Kiểm tra ngay (trường hợp WebView iOS đã chờ xong sẵn)
        var immediate = extractChapter(initialDoc);
        if (immediate) return Response.success(immediate.html);

        var switchedVisible = false;
        for (var attempt = 1; attempt <= 16; attempt++) {
            sleepMs(800);
            var doc = browser.html();
            var extracted = extractChapter(doc);
            if (extracted) {
                if (extracted.isCld) {
                    // Đợi nhẹ applyNodeList() hoàn tất điền từ Hán-Việt
                    sleepMs(350);
                    var settled = extractChapter(browser.html());
                    return Response.success(settled ? settled.html : extracted.html);
                }
                return Response.success(extracted.html);
            }

            var st = inspectPageState(browser);
            if (st.code === "12" || st.code === "13") {
                return Response.error("Sáng Tác Việt yêu cầu đăng nhập tài khoản để đọc chương này" + (st.err ? ": " + st.err : "."));
            }
            if (st.code && st.code !== "0" && st.code !== "7" && st.code !== "21") {
                return Response.error("Sáng Tác Việt báo lỗi: " + (st.err || ("mã " + st.code)));
            }
            if ((st.captcha || st.code === "21") && !switchedVisible) {
                switchedVisible = true;
                if (typeof browser.launchVisible === "function") {
                    var visDoc = browser.launchVisible(target, 120000);
                    if (visDoc) {
                        // Chờ người dùng hoàn tất xác thực trực tiếp trong cửa sổ trình duyệt (tối đa 120s)
                        for (var w = 0; w < 120; w++) {
                            sleepMs(1000);
                            try { if (typeof browser.isClosed === "function" && browser.isClosed()) break; } catch (e) {}
                            var vext = extractChapter(browser.html());
                            if (vext) {
                                sleepMs(350);
                                var vsettled = extractChapter(browser.html());
                                return Response.success(vsettled ? vsettled.html : vext.html);
                            }
                        }
                        return Response.error("Sáng Tác Việt yêu cầu xác thực CAPTCHA nhưng chưa hoàn tất. Hãy mở lại chương và tích vào ô xác thực trên cửa sổ trình duyệt.");
                    }
                }
                return Response.error("Sáng Tác Việt yêu cầu xác thực người dùng (CAPTCHA) tại " + host + ". Hãy mở lại trên máy tính có trình duyệt Chrome/Edge để xác thực.");
            }
            if (attempt === 5 && doc) {
                var mc = doc.select("#maincontent").first();
                if (mc && mc.text().indexOf("Nhấp vào để tải") >= 0) {
                    try { browser.callJs("() => { if (typeof gotox === 'function') gotox(); }", 3000); } catch (e) {}
                }
            }
        }
        return Response.error("Hết thời gian chờ nội dung chương trên Sáng Tác Việt (" + host + ").");
    } catch (e) {
        return Response.error("Lỗi tải chương Sáng Tác Việt: " + e);
    } finally {
        try { browser.close(); } catch (e) {}
    }
}
