package dev.haipham22.leechtext.ui.reader

/** Mở luồng video (.m3u8 HLS / .mp4 / YouTube) trên từng nền tảng:
 * - Windows: tạo trang HTML5 HLS.js player cục bộ và mở ngay trong trình duyệt mặc định (hỗ trợ fullscreen, tua, âm lượng).
 * - iOS: mở thẳng URL trong Safari / AVPlayer (iOS hỗ trợ gốc HLS .m3u8 và .mp4). */
internal expect fun openVideoStream(
    url: String,
    title: String,
)
