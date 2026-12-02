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
        { title: "Mới cập nhật", input: host + "/io/searchtp/searchBooks?find=&minc=0&sort=update&tag=", script: "gen.js" },
        { title: "VIP / Nổi bật", input: host + "/io/searchtp/searchBooks?find=&minc=0&tag=vip,", script: "gen.js" },
        { title: "Truyện Dịch", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=dich", script: "gen.js" },
        { title: "Sáng Tác", input: host + "/io/searchtp/searchBooks?find=&minc=0&host=sangtac", script: "gen.js" }
    ]);
}
