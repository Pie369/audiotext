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

function buildCover(img) {
    if (!img) return "";
    if (img.indexOf("http") === 0) return img;
    return "https://cms.metruyen.com/storage/uploads/" + img.replace(/^\/+/, "");
}

function execute(key, page) {
    var mirrors = getMirrors();
    var pageNum = parseInt(page || "1", 10) || 1;
    var lastStatus = 0;

    // Cách 1 (API chính thức của La Cà Truyện): POST /api/stories/search
    for (var m = 0; m < mirrors.length; m++) {
        var host = mirrors[m];
        var res = fetch(host + "/api/stories/search", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Referer": host + "/search",
                "Origin": host
            },
            body: JSON.stringify({ search: String(key || "").trim(), page: pageNum })
        });
        if (!res.ok) {
            lastStatus = res.status;
            continue;
        }
        var json = res.json();
        var items = (json && (json.data || json.stories)) || [];
        var list = [];
        var seen = {};
        for (var i = 0; i < items.length; i++) {
            var s = items[i];
            if (!s) continue;
            var slug = s.slug || s.story_slug || "";
            if (!slug || seen[slug]) continue;
            seen[slug] = true;
            var author = s.author || s.author_pen_name || s.author_name || "";
            var desc = author ? (author + (s.description ? " · " + s.description : "")) : (s.description || s.story_description || "");
            list.push({
                name: s.title || s.story_title || slug,
                link: host + "/story/" + slug,
                cover: buildCover(s.image || s.story_image || ""),
                description: desc,
                host: host
            });
        }
        var next = list.length >= 12 ? String(pageNum + 1) : "";
        return Response.success(list, next);
    }

    return Response.error("Không tìm kiếm được trên La Cà Truyện (HTTP " + lastStatus + "). Hãy kiểm tra mạng hoặc đổi tên miền trong Cài đặt nguồn.");
}
