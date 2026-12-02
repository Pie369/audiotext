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

function normalizeToHost(u, host) {
    var h = host || getHost();
    if (!u) return h;
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, h);
    return h + (u.indexOf("/") === 0 ? u : "/" + u);
}

function parseChaptersFromDoc(doc, host) {
    var out = [];
    var seen = {};
    var items = doc.select("ul.chapter-list li.chapter-item a");
    if (!items || items.size() === 0) items = doc.select("ul.chapter-list li a");
    if (!items || items.size() === 0) items = doc.select(".chapter-list a[href]");
    for (var i = 0; i < items.size(); i++) {
        var a = items.get(i);
        var href = a.attr("href");
        var title = a.text().trim();
        if (href && title) {
            var full = normalizeToHost(href, host);
            if (!seen[full]) {
                seen[full] = true;
                out.push({
                    name: title,
                    url: full,
                    host: host
                });
            }
        }
    }
    return out;
}

function fetchPageParallel(urls, referer) {
    // Tải song song tối đa 4 trang trên JVM (tránh bị rate-limit), tự fallback sang fetch() (OkHttp + DoH) nếu lỗi DNS/SSL
    try {
        if (typeof java === "undefined" || urls.length === 0) return null;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        var futures = [];
        for (var i = 0; i < urls.length; i++) {
            (function(pageUrl) {
                var task = new java.util.concurrent.Callable({
                    call: function() {
                        try {
                            var conn = new java.net.URL(pageUrl).openConnection();
                            conn.setConnectTimeout(10000);
                            conn.setReadTimeout(12000);
                            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
                            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
                            conn.setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8");
                            if (referer) conn.setRequestProperty("Referer", referer);
                            var is = conn.getInputStream();
                            var reader = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
                            var sb = new java.lang.StringBuilder();
                            var line;
                            while ((line = reader.readLine()) !== null) sb.append(line).append("\n");
                            reader.close();
                            return String(sb.toString());
                        } catch (e) {
                            return "";
                        }
                    }
                });
                futures.push(pool.submit(task));
            })(urls[i]);
        }
        var htmls = [];
        for (var j = 0; j < futures.length; j++) {
            htmls.push(String(futures[j].get()));
        }
        pool.shutdown();
        return htmls;
    } catch (e) {
        return null;
    }
}

function execute(url) {
    var mirrors = getMirrors();
    var rel = pathOf(url).replace(/\/+$/, "");
    var res = null, host = mirrors[0], target = host + rel, lastStatus = 0;
    for (var m = 0; m < mirrors.length; m++) {
        var candidate = mirrors[m];
        var r = fetch(candidate + rel + "/", { headers: { "Referer": candidate + "/" } });
        if (r.ok) { res = r; host = candidate; target = candidate + rel; break; }
        lastStatus = r.status;
    }
    if (!res) return Response.error("Không tải được mục lục Kho Truyện Chữ (HTTP " + lastStatus + ").");
    var doc = res.html();
    if (!doc.select("ul.chapter-list").first()) {
        var storyLink = doc.select("a[href*='/truyen/']").first();
        if (storyLink) {
            target = normalizeToHost(storyLink.attr("href"), host).replace(/\/+$/, "");
            res = fetch(target + "/", { headers: { "Referer": host + "/" } });
            if (!res.ok) return Response.error("Không tải được trang truyện Kho Truyện Chữ (HTTP " + res.status + ").");
            doc = res.html();
        }
    }

    var lastPage = 1;
    var pageEls = doc.select("a.page-numbers");
    for (var i = 0; i < pageEls.size(); i++) {
        var n = parseInt(pageEls.get(i).text().trim(), 10);
        if (!isNaN(n) && n > lastPage) lastPage = n;
    }

    var all = parseChaptersFromDoc(doc, host);
    if (lastPage <= 1) return Response.success(all);

    var extraUrls = [];
    for (var p = 2; p <= lastPage; p++) {
        extraUrls.push(target + "/page/" + p + "/");
    }

    var parallelHtmls = fetchPageParallel(extraUrls, target + "/");
    if (parallelHtmls !== null) {
        for (var k = 0; k < parallelHtmls.length; k++) {
            var h = parallelHtmls[k];
            if (!h) {
                var rf = fetch(extraUrls[k], { headers: { "Referer": target + "/" } });
                if (rf.ok) h = rf.string();
            }
            if (!h) continue;
            var pdoc = Html.parse(h);
            var chaps = parseChaptersFromDoc(pdoc, host);
            for (var c = 0; c < chaps.length; c++) all.push(chaps[c]);
        }
        return Response.success(all);
    }

    for (var u = 0; u < extraUrls.length; u++) {
        var r2 = fetch(extraUrls[u], { headers: { "Referer": target + "/" } });
        if (!r2.ok) continue;
        var chaps2 = parseChaptersFromDoc(r2.html(), host);
        for (var c2 = 0; c2 < chaps2.length; c2++) all.push(chaps2[c2]);
    }
    return Response.success(all);
}
