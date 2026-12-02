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

function execute() {
    var host = getHost();
    return Response.success([
        { title: "🏆 Top Xếp Hạng Qidian", input: host + "/top-qidian/", script: "gen.js" },
        { title: "🕒 Truyện Mới Cập Nhật", input: host + "/truyen-moi/", script: "gen.js" },
        { title: "🔥 Bảng Xếp Hạng & Nổi Bật", input: host + "/", script: "gen.js" },
        { title: "💬 Độc Giả Yêu Cầu Dịch", input: host + "/yeu-cau-dich/", script: "gen.js" },
        { title: "Huyền Huyễn - Tiên Hiệp", input: host + "/the-loai/huyen-huyen-tien-hiep/", script: "gen.js" }
    ]);
}
