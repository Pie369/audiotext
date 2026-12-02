package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.ui.openUrl

internal actual fun openVideoStream(
    url: String,
    title: String,
) {
    // iOS Safari / AVPlayer hỗ trợ phát trực tiếp HLS (.m3u8), MP4 và YouTube
    if (url.isNotBlank()) openUrl(url.trim())
}
