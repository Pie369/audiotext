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

function execute() {
    var host = getHost();
    return Response.success([
        { title: "Tiên Hiệp", input: host + "/category/tien-hiep", script: "gen.js" },
        { title: "Huyền Huyễn", input: host + "/category/huyen-huyen", script: "gen.js" },
        { title: "Xuyên Không", input: host + "/category/xuyen-khong", script: "gen.js" },
        { title: "Trùng Sinh", input: host + "/category/trung-sinh", script: "gen.js" },
        { title: "Sảng Văn", input: host + "/category/sang-van", script: "gen.js" },
        { title: "Dị Giới", input: host + "/category/di-gioi", script: "gen.js" }
    ]);
}
