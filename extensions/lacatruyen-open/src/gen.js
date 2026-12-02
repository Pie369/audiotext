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

function buildCover(img) {
    if (!img) return "";
    if (img.indexOf("http") === 0) return img;
    return "https://cms.metruyen.com/storage/uploads/" + img.replace(/^\/+/, "");
}

function execute(url, page) {
    var host = getHost();
    var target = normalizeToHost(url || host + "/api/stories/top-view-weeks");
    var pageNum = parseInt(page || "1", 10) || 1;

    // Nhánh 1: API danh sách nổi bật / xếp hạng (/api/stories/...) → JSON siêu nhanh
    if (target.indexOf("/api/") >= 0) {
        var apiUrl = target;
        if (pageNum > 1) {
            apiUrl = apiUrl + (apiUrl.indexOf("?") === -1 ? "?" : "&") + "page=" + pageNum;
        }
        var apiRes = fetch(apiUrl, { headers: { "Referer": host + "/" } });
        if (!apiRes.ok) return null;
        var json = apiRes.json();
        var items = (json && (json.data || json.stories)) || [];
        var list = [];
        for (var i = 0; i < items.length; i++) {
            var s = items[i];
            if (!s) continue;
            var slug = s.slug || s.story_slug || "";
            if (!slug) continue;
            var title = s.title || s.story_title || slug;
            var img = buildCover(s.image || s.story_image || "");
            var desc = s.author ? (s.author + (s.description ? " · " + s.description : "")) : (s.description || s.story_description || "");
            list.push({
                name: title,
                link: host + "/story/" + slug,
                cover: img,
                description: desc,
                host: host
            });
        }
        var nextApi = (target.indexOf("new-updates") >= 0 || target.indexOf("/free") >= 0) && list.length >= 12 ? String(pageNum + 1) : "";
        return Response.success(list, nextApi);
    }

    // Nhánh 2: Trang thể loại (/category/...) → parse __NEXT_DATA__
    if (page && page !== "1") {
        target = target + (target.indexOf("?") === -1 ? "?" : "&") + "page=" + page;
    }
    var res = fetch(target);
    if (!res.ok) return null;
    var doc = res.html();
    var list2 = [];
    var ndEl = doc.select("script#__NEXT_DATA__").first();
    if (ndEl) {
        try {
            var nd = JSON.parse(ndEl.html());
            var stories = (nd.props && nd.props.pageProps && nd.props.pageProps.initialStories) || [];
            for (var j = 0; j < stories.length; j++) {
                var st = stories[j];
                list2.push({
                    name: st.story_title || st.story_slug,
                    link: host + "/story/" + st.story_slug,
                    cover: buildCover(st.story_image || ""),
                    description: st.story_description || "",
                    host: host
                });
            }
        } catch (e) {}
    }
    var next = list2.length >= 12 ? String(pageNum + 1) : "";
    return Response.success(list2, next);
}
