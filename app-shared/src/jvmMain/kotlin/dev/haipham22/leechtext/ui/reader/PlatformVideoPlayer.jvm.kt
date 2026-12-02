package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.ui.openUrl
import java.io.File

internal actual fun openVideoStream(
    url: String,
    title: String,
) {
    val clean = url.trim()
    if (clean.isEmpty()) return
    val lower = clean.lowercase()
    // YouTube hoặc trang embed: mở trực tiếp bằng trình duyệt mặc định
    if (lower.contains("youtube.com") || lower.contains("youtu.be") || (!lower.contains(".m3u8") && !lower.contains(".mp4") && !lower.contains(".webm"))) {
        openUrl(clean)
        return
    }
    // Luồng .m3u8 (HLS) hoặc .mp4: tạo trang HTML5 HLS.js player gọn nhẹ để xem trực tiếp trên Windows
    runCatching {
        val safeTitle = title.replace("<", "&lt;").replace(">", "&gt;")
        val safeUrl = clean.replace("\\", "\\\\").replace("'", "\\'")
        val html =
            """
            <!DOCTYPE html>
            <html lang="vi">
            <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1" />
            <title>$safeTitle — Audiotext Player</title>
            <script src="https://cdn.jsdelivr.net/npm/hls.js@latest"></script>
            <style>
              body { margin:0; background:#0b0f14; color:#e6eef8; font-family:system-ui,sans-serif; display:flex; flex-direction:column; height:100vh; }
              header { padding:12px 20px; background:#121923; display:flex; justify-content:space-between; align-items:center; font-size:15px; font-weight:600; }
              main { flex:1; display:flex; align-items:center; justify-content:center; padding:12px; }
              video { width:100%; max-width:1280px; max-height:85vh; background:#000; border-radius:10px; box-shadow:0 12px 32px rgba(0,0,0,.6); }
              a { color:#5eead4; text-decoration:none; font-size:13px; }
            </style>
            </head>
            <body>
            <header><span>$safeTitle</span><a href="$clean" target="_blank">Link gốc</a></header>
            <main><video id="v" controls autoplay playsinline></video></main>
            <script>
              const src = '$safeUrl';
              const v = document.getElementById('v');
              if (src.toLowerCase().includes('.m3u8') && window.Hls && Hls.isSupported()) {
                const hls = new Hls();
                hls.loadSource(src);
                hls.attachMedia(v);
              } else {
                v.src = src;
              }
            </script>
            </body>
            </html>
            """.trimIndent()
        val f = File(System.getProperty("java.io.tmpdir"), "audiotext-video-player.html")
        f.writeText(html, Charsets.UTF_8)
        if (java.awt.Desktop.isDesktopSupported()) {
            java.awt.Desktop.getDesktop().browse(f.toURI())
        } else {
            openUrl(f.toURI().toString())
        }
    }.onFailure {
        openUrl(clean)
    }
}
