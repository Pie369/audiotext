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

function execute() {
    var host = getHost();
    return Response.success([
        { title: "🔥 Thịnh Hành Tuần", input: host + "/io/searchtp/searchBooks?find=&minc=0&sort=viewweek&tag=", script: "gen.js" },
        { title: "🕒 Mới Cập Nhật", input: host + "/io/searchtp/searchBooks?find=&minc=0&sort=update&tag=", script: "gen.js" },
        { title: "🆕 Truyện Mới Đăng", input: host + "/io/searchtp/searchBooks?find=&minc=0&sort=new&tag=", script: "gen.js" },
        { title: "💎 VIP / Đề Cử Hot", input: host + "/io/searchtp/searchBooks?find=&minc=0&tag=vip,&sort=viewweek", script: "gen.js" },
        { title: "📖 Truyện Dịch", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=dich&sort=update", script: "gen.js" },
        { title: "✍️ Sáng Tác", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=sangtac&sort=update", script: "gen.js" },
        { title: "🏆 Top Qidian (Khởi Điểm)", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=qidian&sort=viewweek", script: "gen.js" },
        { title: "🍅 Top Fanqie (Cà Chua)", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=fanqie&sort=viewweek", script: "gen.js" },
        { title: "📚 Top 69shu (Free)", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=69shu&sort=viewweek", script: "gen.js" },
        { title: "⚡ Top Faloo (Phi Lư)", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=faloo&sort=viewweek", script: "gen.js" },
        { title: "🎭 Top Ciweimao (Đồng Nhân)", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=ciweimao&sort=viewweek", script: "gen.js" }
    ]);
}
