function getHost() {
    var h = "";
    try { if (typeof BASE_HOST !== "undefined" && BASE_HOST) h = String(BASE_HOST); } catch (e) {}
    if (!h) { try { if (typeof localConfig !== "undefined") h = localConfig.getItem("BASE_HOST") || ""; } catch (e) {} }
    if (!h) { try { if (typeof BASE_URL !== "undefined" && BASE_URL) h = String(BASE_URL); } catch (e) {} }
    if (!h) h = "https://lacatruyen.space";
    h = h.trim().replace(/\/+$/, "");
    if (h.indexOf("http") !== 0) h = "https://" + h;
    return h;
}

function getMirrors() {
    var primary = getHost();
    var oldDomains = { "https://lacatruyen.email": 1, "https://lacatruyen.live": 1, "https://lacatruyen.homes": 1, "https://lacatruyen.vip": 1 };
    var all = oldDomains[primary]
        ? ["https://lacatruyen.space", primary, "https://lacatruyen.email", "https://lacatruyen.live", "https://lacatruyen.homes", "https://lacatruyen.vip"]
        : [primary, "https://lacatruyen.space", "https://lacatruyen.email", "https://lacatruyen.live", "https://lacatruyen.homes", "https://lacatruyen.vip"];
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
    if (!res) return Response.error("Không tải được thông tin truyện trên La Cà Truyện (HTTP " + lastStatus + ").");
    var doc = res.html();
    var ndEl = doc.select("script#__NEXT_DATA__").first();
    if (ndEl) {
        try {
            var nd = JSON.parse(ndEl.html());
            var story = nd.props && nd.props.pageProps && nd.props.pageProps.story;
            if (story) {
                var img = story.image || "";
                if (img && img.indexOf("http") !== 0) img = "https://cms.metruyen.com/storage/uploads/" + img;
                return Response.success({
                    name: story.title || "",
                    cover: img,
                    author: story.author || story.author_pen_name || "Đang cập nhật",
                    description: story.detail || story.description || "",
                    detail: story.description || "",
                    host: host,
                    ongoing: story.status !== "full" && story.status !== "completed"
                });
            }
        } catch (e) {}
    }
    return Response.success({
        name: doc.select("h1").text().trim(),
        cover: doc.select("meta[property='og:image']").attr("content") || "",
        author: "Đang cập nhật",
        description: doc.select("meta[property='og:description']").attr("content") || "",
        detail: "",
        host: host,
        ongoing: true
    });
}
