package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.ui.openUrl
import java.io.File

internal actual fun openVideoStream(
    url: String,
    title: String,
    referer: String?,
    userAgent: String?,
) {
    val clean = url.trim()
    if (clean.isEmpty()) return
    val lower = clean.lowercase()
    val isHlsOrDirect =
        lower.contains(".m3u8") ||
            lower.contains(".mp4") ||
            lower.contains(".webm") ||
            lower.startsWith("data:application/x-mpegurl") ||
            lower.startsWith("data:application/vnd.apple.mpegurl")
    // YouTube hoặc trang embed: mở trực tiếp bằng trình duyệt mặc định
    if (lower.contains("youtube.com") || lower.contains("youtu.be") || !isHlsOrDirect) {
        openUrl(clean)
        return
    }
    // Luồng .m3u8 (HLS) hoặc .mp4: tạo trang HTML5 HLS.js player gọn nhẹ để xem trực tiếp trên PC
    runCatching {
        val safeTitle = title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val safeUrl = clean.replace("\\", "\\\\").replace("'", "\\'")
        val isM3u8 =
            lower.contains(".m3u8") ||
                lower.startsWith("data:application/x-mpegurl") ||
                lower.startsWith("data:application/vnd.apple.mpegurl")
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
              header { padding:12px 20px; background:#121923; display:flex; justify-content:space-between; align-items:center; font-size:15px; font-weight:600; gap:12px; }
              main { flex:1; display:flex; align-items:center; justify-content:center; padding:12px; }
              video { width:100%; max-width:1280px; max-height:85vh; background:#000; border-radius:10px; box-shadow:0 12px 32px rgba(0,0,0,.6); }
              a { color:#5eead4; text-decoration:none; font-size:13px; white-space:nowrap; }
            </style>
            </head>
            <body>
            <header><span>$safeTitle</span><a href="$clean" target="_blank">Link gốc</a></header>
            <main><video id="v" controls autoplay playsinline></video></main>
            <script>
              const src = '$safeUrl';
              const v = document.getElementById('v');
              if ($isM3u8 && window.Hls && Hls.isSupported()) {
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

private fun findVlcExecutable(): String? {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val candidates =
        when {
            os.contains("win") -> {
                val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
                listOfNotNull(
                    """C:\Program Files\VideoLAN\VLC\vlc.exe""",
                    """C:\Program Files (x86)\VideoLAN\VLC\vlc.exe""",
                    localAppData.takeIf { it.isNotBlank() }?.let { """$it\Programs\VideoLAN\VLC\vlc.exe""" },
                )
            }

            os.contains("mac") -> listOf("/Applications/VLC.app/Contents/MacOS/VLC")

            else -> listOf("/usr/bin/vlc", "/usr/local/bin/vlc", "/snap/bin/vlc")
        }
    candidates.firstOrNull { File(it).exists() }?.let { return it }
    // Fallback tìm vlc trong PATH hệ thống
    val pathDirs = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
    val binName = if (os.contains("win")) "vlc.exe" else "vlc"
    return pathDirs.map { File(it, binName) }.firstOrNull { it.exists() && it.canExecute() }?.absolutePath
}

internal actual fun openVideoInVlc(
    url: String,
    title: String,
    referer: String?,
): Boolean {
    val clean = url.trim()
    if (clean.isEmpty()) return false
    val vlc = findVlcExecutable() ?: return false
    return runCatching {
        val cmd = mutableListOf(vlc)
        if (title.isNotBlank()) cmd.add("--meta-title=$title")
        if (!referer.isNullOrBlank()) cmd.add("--http-referrer=${referer.trim()}")
        cmd.add(clean)
        ProcessBuilder(cmd).start()
        true
    }.getOrDefault(false)
}

internal actual fun openVideoInBrowser(url: String) {
    if (url.isNotBlank()) openUrl(url.trim())
}
