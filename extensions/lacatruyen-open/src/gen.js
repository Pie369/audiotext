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

function pathOf(u, fallbackPath) {
    if (!u) return fallbackPath;
    if (u.indexOf("http") === 0) return u.replace(/^https?:\/\/[^\/]+/i, "") || fallbackPath;
    return u.indexOf("/") === 0 ? u : "/" + u;
}

function buildCover(img) {
    if (!img) return "";
    if (img.indexOf("http") === 0) return img;
    return "https://cms.metruyen.com/storage/uploads/" + img.replace(/^\/+/, "");
}

function execute(url, page) {
    var mirrors = getMirrors();
    var rel = pathOf(url, "/api/stories/top-view-weeks");
    var pageNum = parseInt(page || "1", 10) || 1;
    var lastStatus = 0;

    // Nhánh 1: API danh sách nổi bật / xếp hạng (/api/stories/...) → JSON siêu nhanh
    if (rel.indexOf("/api/") >= 0) {
        var apiRel = rel;
        if (pageNum > 1) {
            apiRel = apiRel + (apiRel.indexOf("?") === -1 ? "?" : "&") + "page=" + pageNum;
        }
        for (var m = 0; m < mirrors.length; m++) {
            var host = mirrors[m];
            var apiRes = fetch(host + apiRel, { headers: { "Referer": host + "/" } });
            if (!apiRes.ok) {
                lastStatus = apiRes.status;
                continue;
            }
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
                var author = s.author || s.author_pen_name || s.author_name || "";
                var desc = author ? (author + (s.description ? " · " + s.description : "")) : (s.description || s.story_description || "");
                list.push({
                    name: title,
                    link: host + "/story/" + slug,
                    cover: img,
                    description: desc,
                    host: host
                });
            }
            var nextApi = (rel.indexOf("new-updates") >= 0 || rel.indexOf("/free") >= 0) && list.length >= 12 ? String(pageNum + 1) : "";
            return Response.success(list, nextApi);
        }
        return Response.error("Không kết nối được La Cà Truyện (HTTP " + lastStatus + "). Hãy kiểm tra mạng hoặc đổi tên miền trong Cài đặt nguồn.");
    }

    // Nhánh 2: Trang thể loại (/category/...) → parse __NEXT_DATA__
    var catRel = rel;
    if (page && page !== "1") {
        catRel = catRel + (catRel.indexOf("?") === -1 ? "?" : "&") + "page=" + page;
    }
    for (var m2 = 0; m2 < mirrors.length; m2++) {
        var host2 = mirrors[m2];
        var res = fetch(host2 + catRel, { headers: { "Referer": host2 + "/" } });
        if (!res.ok) {
            lastStatus = res.status;
            continue;
        }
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
                        link: host2 + "/story/" + st.story_slug,
                        cover: buildCover(st.story_image || ""),
                        description: st.story_description || "",
                        host: host2
                    });
                }
            } catch (e) {}
        }
        var next = list2.length >= 12 ? String(pageNum + 1) : "";
        return Response.success(list2, next);
    }
    return Response.error("Không tải được danh mục La Cà Truyện (HTTP " + lastStatus + ").");
}
