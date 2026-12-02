package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.ui.openUrl
import dev.haipham22.leechtext.ui.topMostIosViewController
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.play
import platform.AVKit.AVPlayerViewController
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private fun isDirectIosStream(url: String): Boolean {
    val lower = url.lowercase()
    if (lower.contains("youtube.com") || lower.contains("youtu.be")) return false
    return lower.contains(".m3u8") ||
        lower.contains(".mp4") ||
        lower.contains(".mov") ||
        lower.contains(".m4v") ||
        lower.contains(".ts") ||
        lower.startsWith("data:application/x-mpegurl") ||
        lower.startsWith("data:application/vnd.apple.mpegurl")
}

private fun percentEncodeQuery(value: String): String {
    val hex = "0123456789ABCDEF"
    val sb = StringBuilder(value.length * 2)
    for (b in value.encodeToByteArray()) {
        val c = b.toInt() and 0xFF
        val unreserved =
            (c in 'A'.code..'Z'.code) ||
                (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
        if (unreserved) {
            sb.append(c.toChar())
        } else {
            sb.append('%')
            sb.append(hex[(c shr 4) and 0x0F])
            sb.append(hex[c and 0x0F])
        }
    }
    return sb.toString()
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun openVideoStream(
    url: String,
    title: String,
    referer: String?,
    userAgent: String?,
) {
    val clean = url.trim()
    if (clean.isEmpty()) return
    if (!isDirectIosStream(clean)) {
        openUrl(clean)
        return
    }
    val nsUrl = NSURL.URLWithString(clean)
    if (nsUrl == null) {
        openUrl(clean)
        return
    }
    dispatch_async(dispatch_get_main_queue()) {
        val topVc = topMostIosViewController()
        if (topVc == null) {
            openUrl(clean)
            return@dispatch_async
        }
        runCatching {
            // Đảm bảo vẫn phát tiếng ngay cả khi iPhone đang gạt cần im lặng
            val session = AVAudioSession.sharedInstance()
            session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            session.setActive(true, error = null)

            val headers = LinkedHashMap<Any?, Any>()
            if (!referer.isNullOrBlank()) headers["Referer"] = referer.trim()
            if (!userAgent.isNullOrBlank()) headers["User-Agent"] = userAgent.trim()

            val options: Map<Any?, *>? =
                if (headers.isNotEmpty()) {
                    mapOf<Any?, Any>("AVURLAssetHTTPHeaderFieldsKey" to headers)
                } else {
                    null
                }
            val asset = AVURLAsset.URLAssetWithURL(nsUrl, options)
            val item = AVPlayerItem.playerItemWithAsset(asset)
            val player = AVPlayer.playerWithPlayerItem(item)
            val playerVc = AVPlayerViewController()
            playerVc.player = player
            topVc.presentViewController(playerVc, animated = true) {
                player.play()
            }
        }.onFailure {
            openUrl(clean)
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun openVideoInVlc(
    url: String,
    title: String,
    referer: String?,
): Boolean {
    val clean = url.trim()
    if (clean.isEmpty()) return false
    val app = UIApplication.sharedApplication
    val encodedUrl = percentEncodeQuery(clean)
    val encodedTitle = percentEncodeQuery(title.trim())
    val callbackUrl =
        buildString {
            append("vlc-x-callback://x-callback-url/stream?url=")
            append(encodedUrl)
            if (encodedTitle.isNotEmpty()) {
                append("&filename=")
                append(encodedTitle)
            }
        }
    val candidates =
        listOfNotNull(
            NSURL.URLWithString(callbackUrl),
            NSURL.URLWithString("vlc://$clean"),
        )
    for (candidate in candidates) {
        if (app.canOpenURL(candidate)) {
            dispatch_async(dispatch_get_main_queue()) {
                app.openURL(candidate, options = emptyMap<Any?, Any>(), completionHandler = null)
            }
            return true
        }
    }
    return false
}

internal actual fun openVideoInBrowser(url: String) {
    if (url.isNotBlank()) openUrl(url.trim())
}
