package dev.haipham22.leechtext.ui.reader

/**
 * Mở luồng video (.m3u8 HLS / .mp4 / YouTube / embed) trên từng nền tảng:
 * - iOS: phát trực tiếp trong app bằng AVPlayerViewController (hỗ trợ HLS .m3u8 + Referer/UA header);
 *   fallback Safari cho trang YouTube / embed.
 * - Desktop (Windows/macOS/Linux): tạo trang HTML5 HLS.js player cục bộ (hỗ trợ fullscreen, tua, chọn chất lượng).
 */
internal expect fun openVideoStream(
    url: String,
    title: String,
    referer: String? = null,
    userAgent: String? = null,
)

/**
 * Mở luồng video trực tiếp bằng ứng dụng VLC ngoài:
 * - iOS: dùng `vlc-x-callback://x-callback-url/stream?url=...` (cần cài VLC for Mobile).
 * - Desktop: tự tìm VLC đã cài trên máy và mở kèm `--meta-title` / `--http-referrer`.
 * Trả về `true` nếu mở được VLC, `false` nếu thiết bị chưa cài VLC.
 */
internal expect fun openVideoInVlc(
    url: String,
    title: String,
    referer: String? = null,
): Boolean

/** Mở link video/embed trực tiếp bằng trình duyệt mặc định của hệ thống. */
internal expect fun openVideoInBrowser(url: String)
