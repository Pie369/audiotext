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

function execute(key, page) {
    var host = getHost();
    var target = host + "/search?keyword=" + encodeURIComponent(key);
    var res = fetch(target);
    if (!res.ok) return Response.success([], "");
    var doc = res.html();
    var list = [];
    var seen = {};
    var ndEl = doc.select("script#__NEXT_DATA__").first();
    if (ndEl) {
        try {
            var nd = JSON.parse(ndEl.html());
            var pp = (nd.props && nd.props.pageProps) || {};
            var stories = pp.initialStories || pp.stories || [];
            for (var i = 0; i < stories.length; i++) {
                var s = stories[i];
                var slug = s.story_slug || s.slug;
                if (!slug || seen[slug]) continue;
                seen[slug] = true;
                var img = s.story_image || s.image || "";
                if (img && img.indexOf("http") !== 0) img = "https://cms.metruyen.com/storage/uploads/" + img;
                list.push({
                    name: s.story_title || s.title || slug,
                    link: host + "/story/" + slug,
                    cover: img,
                    description: s.story_description || s.description || "",
                    host: host
                });
            }
        } catch (e) {}
    }
    if (list.length === 0) {
        var links = doc.select("a[href*='/story/']");
        for (var j = 0; j < links.size(); j++) {
            var a = links.get(j);
            var href = a.attr("href");
            var name = a.text().trim();
            if (!href || !name || seen[href]) continue;
            seen[href] = true;
            list.push({
                name: name,
                link: href.indexOf("http") === 0 ? href : host + href,
                cover: a.select("img").attr("src") || "",
                description: "",
                host: host
            });
        }
    }
    return Response.success(list, "");
}
