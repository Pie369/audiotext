function getHost() {
    var h = "";
    try { if (typeof BASE_HOST !== "undefined" && BASE_HOST) h = String(BASE_HOST); } catch (e) {}
    if (!h) { try { if (typeof localConfig !== "undefined") h = localConfig.getItem("BASE_HOST") || ""; } catch (e) {} }
    if (!h) { try { if (typeof BASE_URL !== "undefined" && BASE_URL) h = String(BASE_URL); } catch (e) {} }
    if (!h) h = "https://lacatruyen.space";
    h = h.trim().replace(/\/+$/, "");
    if (h.indexOf("http") !== 0) h = "https://" + h;
    if (h === "https://lacatruyen.email" || h === "https://lacatruyen.live" || h === "https://lacatruyen.homes" || h === "https://lacatruyen.vip") {
        h = "https://lacatruyen.space";
    }
    return h;
}

function execute() {
    var host = getHost();
    return Response.success([
        { title: "🔥 Thịnh Hành Tuần", input: host + "/api/stories/top-view-weeks", script: "gen.js" },
        { title: "🕒 Mới Cập Nhật", input: host + "/api/stories/new-updates", script: "gen.js" },
        { title: "📈 Top Thịnh Hành", input: host + "/api/stories/top-trending-month", script: "gen.js" },
        { title: "⭐ Top View Tháng", input: host + "/api/stories/top-view-months", script: "gen.js" },
        { title: "⚡ Top View Ngày", input: host + "/api/stories/top-view-day", script: "gen.js" },
        { title: "💎 Biên Tập Đề Cử", input: host + "/api/stories/hidden-gems?tier=editor", script: "gen.js" },
        { title: "🌟 Ngôi Sao Mới Nổi", input: host + "/api/stories/rising-stars", script: "gen.js" },
        { title: "🎧 Top Audio", input: host + "/api/stories/top-audio", script: "gen.js" },
        { title: "🎁 Truyện Miễn Phí", input: host + "/api/stories/free", script: "gen.js" },
        { title: "Tiên Hiệp", input: host + "/category/tien-hiep", script: "gen.js" },
        { title: "Huyền Huyễn", input: host + "/category/huyen-huyen", script: "gen.js" },
        { title: "Đô Thị", input: host + "/category/do-thi", script: "gen.js" },
        { title: "Võng Du", input: host + "/category/vong-du", script: "gen.js" },
        { title: "Khoa Huyễn", input: host + "/category/khoa-huyen", script: "gen.js" },
        { title: "Linh Dị", input: host + "/category/linh-di", script: "gen.js" },
        { title: "Đồng Nhân", input: host + "/category/dong-nhan", script: "gen.js" },
        { title: "Xuyên Không", input: host + "/category/xuyen-khong", script: "gen.js" },
        { title: "Trùng Sinh", input: host + "/category/trung-sinh", script: "gen.js" },
        { title: "Sảng Văn", input: host + "/category/sang-van", script: "gen.js" },
        { title: "Dị Giới", input: host + "/category/di-gioi", script: "gen.js" }
    ]);
}
