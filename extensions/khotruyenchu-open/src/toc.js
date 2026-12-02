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

function normalizeToHost(u) {
    var host = getHost();
    if (!u) return host;
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, host);
    return host + (u.indexOf("/") === 0 ? u : "/" + u);
}

function parseChaptersFromDoc(doc, host) {
    var out = [];
    var items = doc.select("ul.chapter-list li.chapter-item a");
    for (var i = 0; i < items.size(); i++) {
        var a = items.get(i);
        var href = a.attr("href");
        var title = a.text().trim();
        if (href && title) {
            out.push({
                name: title,
                url: normalizeToHost(href),
                host: host
            });
        }
    }
    return out;
}

function fetchPageParallel(urls) {
    // Tải song song tối đa 8 trang cùng lúc trên JVM (nhanh gấp 8–10 lần so với tải tuần tự từng trang!)
    try {
        if (typeof java === "undefined") return null;
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        var futures = [];
        for (var i = 0; i < urls.length; i++) {
            (function(pageUrl) {
                var task = new java.util.concurrent.Callable({
                    call: function() {
                        try {
                            var conn = new java.net.URL(pageUrl).openConnection();
                            conn.setConnectTimeout(10000);
                            conn.setReadTimeout(12000);
                            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36");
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
    var host = getHost();
    var target = normalizeToHost(url).replace(/\/+$/, "");
    var res = fetch(target + "/");
    if (!res.ok) return null;
    var doc = res.html();
    if (!doc.select("ul.chapter-list").first()) {
        var storyLink = doc.select("a[href*='/truyen/']").first();
        if (storyLink) {
            target = normalizeToHost(storyLink.attr("href")).replace(/\/+$/, "");
            res = fetch(target + "/");
            if (!res.ok) return null;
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

    // Nhánh nhanh (Windows JVM): tải song song 8 luồng + parse bằng Html.parse; trang nào lỗi fallback sang fetch() (OkHttp)
    var parallelHtmls = fetchPageParallel(extraUrls);
    if (parallelHtmls !== null) {
        for (var k = 0; k < parallelHtmls.length; k++) {
            var h = parallelHtmls[k];
            if (!h) {
                var rf = fetch(extraUrls[k]);
                if (rf.ok) h = rf.text();
            }
            if (!h) continue;
            var pdoc = Html.parse(h);
            var chaps = parseChaptersFromDoc(pdoc, host);
            for (var c = 0; c < chaps.length; c++) all.push(chaps[c]);
        }
        return Response.success(all);
    }

    // Fallback (iOS): tải tuần tự bằng fetch()
    for (var u = 0; u < extraUrls.length; u++) {
        var r2 = fetch(extraUrls[u]);
        if (!r2.ok) continue;
        var chaps2 = parseChaptersFromDoc(r2.html(), host);
        for (var c2 = 0; c2 < chaps2.length; c2++) all.push(chaps2[c2]);
    }
    return Response.success(all);
}
