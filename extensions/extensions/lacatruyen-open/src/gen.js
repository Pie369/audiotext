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

function execute(url, page) {
    var host = getHost();
    var target = normalizeToHost(url || host + "/category/tien-hiep");
    if (page && page !== "1") {
        target = target + (target.indexOf("?") === -1 ? "?" : "&") + "page=" + page;
    }
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();
    var list = [];
    var ndEl = doc.select("script#__NEXT_DATA__").first();
    if (ndEl) {
        try {
            var nd = JSON.parse(ndEl.html());
            var stories = (nd.props && nd.props.pageProps && nd.props.pageProps.initialStories) || [];
            for (var i = 0; i < stories.length; i++) {
                var s = stories[i];
                var img = s.story_image || "";
                if (img && img.indexOf("http") !== 0) img = "https://cms.metruyen.com/storage/uploads/" + img;
                list.push({
                    name: s.story_title || s.story_slug,
                    link: host + "/story/" + s.story_slug,
                    cover: img,
                    description: s.story_description || "",
                    host: host
                });
            }
        } catch (e) {}
    }
    var next = list.length >= 12 ? String((parseInt(page || "1", 10) || 1) + 1) : "";
    return Response.success(list, next);
}
