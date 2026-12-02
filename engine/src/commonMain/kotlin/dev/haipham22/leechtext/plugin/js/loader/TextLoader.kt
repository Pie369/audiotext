package dev.haipham22.leechtext.plugin.js.loader

import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.JSList
import dev.haipham22.leechtext.plugin.js.api.JsValueBridge

/**
 * Loader nội dung chương đa phương tiện (Truyện chữ + Truyện tranh + Video/Phim + Audio):
 * - Novel: String HTML/text hoặc Map {body|content|text}.
 * - Comic: List/Array các URL ảnh (hoặc Map {link|url|src|data}) → chuyển thành `<img src="..." />` từng dòng.
 * - Video/Phim: List các track `[{title, data, type}]` hoặc Map `{type, data/url/stream}` →
 *   chuyển thành `<video data-title="..." data-type="..." src="..."></video>` để trình phát Video đọc trực tiếp.
 */
class TextLoader private constructor(
    log: EngineLogger,
    plugin: PluginEntity,
) : AbstractLoader<String>(log, plugin) {
    companion object {
        fun with(
            plugin: PluginEntity,
            log: EngineLogger,
        ): TextLoader = TextLoader(log, plugin)
    }

    private fun trackScript(): String? = plugin.trackGetter?.takeIf { it.isNotBlank() }
        ?: plugin.extraScripts?.get("track.js")?.takeIf { it.isNotBlank() }

    override fun getScript(): String? = plugin.chapGetter?.takeIf { it.isNotBlank() }
        ?: if (plugin.group == "video" || plugin.group == "audio") trackScript() else null

    override fun getLoaderType(): LoaderType = LoaderType.TEXT

    /** Lưu thông báo lỗi từ Response.error(...) của plugin để UI hiển thị trực tiếp cho người dùng. */
    var lastError: String? = null
        private set

    override fun processResult(
        result: Any?,
        url: String?,
    ): String? {
        lastError = null
        if (!Response.isSuccess(result)) {
            val errorMsg = Response.getErrorMessage(result)
            lastError = errorMsg
            log.add("[TextLoader] Error response: $errorMsg")
            return ""
        }

        val data = Response.getData(result) ?: return ""

        // 1. Mảng / List: Truyện tranh (mảng link ảnh) HOẶC Video tracks ([{title, data, type}])
        val items = extractItems(data)
        if (items != null) {
            return formatMediaList(items)
        }

        // 2. Map / Object: truyện chữ {body|content|text} hoặc video/audio {data|url|link|src, headers}
        if (data is Map<*, *>) {
            val prose = listOf("body", "content", "text").firstNotNullOfOrNull { JSResponse.getString(data[it]) }
            if (!prose.isNullOrBlank()) return prose
            val mediaUrl = listOf("data", "url", "link", "src", "stream", "video").firstNotNullOfOrNull { JSResponse.getString(data[it]) }
            if (!mediaUrl.isNullOrBlank()) {
                val title = JSResponse.getString(data["title"]) ?: "Phát trực tiếp"
                val type =
                    guessMediaType(mediaUrl).let { guessed ->
                        if (guessed == "video") JSResponse.getString(data["type"]) ?: "video" else guessed
                    }
                val (referer, ua) = extractHeaders(data["headers"])
                return formatMediaEntry(mediaUrl, title, type, referer, ua)
            }
        }

        // 3. String trực tiếp (novel HTML/text hoặc link video/ảnh đơn)
        val str = JSResponse.getString(data) ?: return ""
        val trimmed = str.trim()
        if (plugin.group == "video" && (trimmed.startsWith("http://") || trimmed.startsWith("https://"))) {
            return formatMediaEntry(trimmed, "Phát trực tiếp", guessMediaType(trimmed))
        }
        return str
    }

    private fun extractItems(data: Any?): List<Any?>? = when {
        data is List<*> -> data
        data is JSList -> (0 until data.size).map { data[it] }
        JsValueBridge.sizeOf(data) >= 0 -> (0 until JsValueBridge.sizeOf(data)).map { JsValueBridge.itemAt(data, it) }
        else -> null
    }

    private fun formatMediaList(items: List<Any?>): String {
        val sb = StringBuilder()
        val isVideoPlugin = plugin.group == "video" || plugin.group == "audio"
        val trackJs = if (isVideoPlugin && !plugin.chapGetter.isNullOrBlank()) trackScript() else null
        for ((idx, item) in items.withIndex()) {
            if (item == null) continue
            if (item is Map<*, *>) {
                val mediaUrl =
                    listOf("data", "url", "link", "src", "stream")
                        .firstNotNullOfOrNull { JSResponse.getString(item[it]) }
                        ?.trim()
                        .orEmpty()
                if (mediaUrl.isEmpty()) continue
                val title = JSResponse.getString(item["title"]) ?: JSResponse.getString(item["name"]) ?: "Server ${idx + 1}"
                val explicitType = JSResponse.getString(item["type"])
                val (referer, ua) = extractHeaders(item["headers"])
                // Video plugin 2 tầng (chap.js → track.js, vd NguonC): giải link embed ra luồng .m3u8/.mp4 thật
                val resolved =
                    if (trackJs != null && !looksLikeDirectPlayable(mediaUrl)) {
                        resolveVideoTrack(trackJs, mediaUrl, title)
                    } else {
                        null
                    }
                if (resolved != null) {
                    sb.append(resolved).append('\n')
                    // Giữ thêm link embed gốc làm phương án dự phòng nếu player ngoài cần
                    if (mediaUrl.startsWith("http")) {
                        sb.append(formatMediaEntry(mediaUrl, "$title (Web)", "embed", referer, ua)).append('\n')
                    }
                } else {
                    val mediaType = explicitType ?: if (isVideoPlugin || looksLikeVideo(mediaUrl)) guessMediaType(mediaUrl) else "image"
                    sb.append(formatMediaEntry(mediaUrl, title, mediaType, referer, ua)).append('\n')
                }
            } else {
                val s = JSResponse.getString(item)?.trim().orEmpty()
                if (s.isEmpty()) continue
                val mediaType = if (isVideoPlugin || looksLikeVideo(s)) guessMediaType(s) else "image"
                sb.append(formatMediaEntry(s, "Server ${idx + 1}", mediaType)).append('\n')
            }
        }
        return sb.toString().trim()
    }

    /** Chạy track.js trong sandbox riêng để giải link embed thành luồng phát trực tiếp + headers. */
    private fun resolveVideoTrack(
        trackJs: String,
        trackData: String,
        fallbackTitle: String,
    ): String? {
        var sandbox: dev.haipham22.leechtext.plugin.js.sandbox.JsSandbox? = null
        return try {
            val base = plugin.source?.takeIf { it.isNotEmpty() } ?: dev.haipham22.leechtext.util.parseBaseUrl(trackData)
            sandbox =
                dev.haipham22.leechtext.plugin.js.sandbox.createSandbox(log) {
                    loaderType = LoaderType.TEXT
                    baseUrl = base
                    targetUrl = trackData
                    if (!plugin.source.isNullOrEmpty()) pluginSource = plugin.source
                    if (!plugin.config.isNullOrEmpty()) pluginConfig = plugin.config
                    if (!plugin.extraScripts.isNullOrEmpty()) extraScripts = plugin.extraScripts
                }
            if (!sandbox.execute(trackJs, "track.js")) return null
            val res = sandbox.callFunction("execute", trackData) ?: return null
            if (!Response.isSuccess(res)) return null
            val payload = Response.getData(res) as? Map<*, *> ?: return null
            val streamUrl =
                listOf("data", "url", "link", "src", "stream")
                    .firstNotNullOfOrNull { JSResponse.getString(payload[it]) }
                    ?.trim()
                    .orEmpty()
            if (streamUrl.isEmpty()) return null
            val (ref, ua) = extractHeaders(payload["headers"])
            val title = JSResponse.getString(payload["title"]) ?: fallbackTitle
            val type = guessMediaType(streamUrl).let { guessed ->
                if (guessed == "video") JSResponse.getString(payload["type"]) ?: "video" else guessed
            }
            formatMediaEntry(streamUrl, title, type, ref, ua)
        } catch (e: Exception) {
            log.add("[TextLoader] track.js resolve failed: ${e.message}")
            null
        } finally {
            sandbox?.close()
        }
    }

    private fun extractHeaders(headersObj: Any?): Pair<String?, String?> {
        val map = headersObj as? Map<*, *> ?: return null to null
        var referer: String? = null
        var ua: String? = null
        for ((k, v) in map) {
            val key = k?.toString() ?: continue
            val value = JSResponse.getString(v)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (key.equals("Referer", ignoreCase = true)) referer = value
            if (key.equals("User-Agent", ignoreCase = true)) ua = value
        }
        return referer to ua
    }

    private fun formatMediaEntry(
        url: String,
        title: String,
        type: String,
        referer: String? = null,
        userAgent: String? = null,
    ): String {
        val safeUrl = url.replace("\"", "&quot;")
        val safeTitle = title.replace("\"", "&quot;")
        val safeType = type.replace("\"", "&quot;")
        return if (type == "image") {
            "<img src=\"$safeUrl\" />"
        } else {
            val refAttr = referer?.let { " data-referer=\"${it.replace("\"", "&quot;")}\"" }.orEmpty()
            val uaAttr = userAgent?.let { " data-ua=\"${it.replace("\"", "&quot;")}\"" }.orEmpty()
            "<video data-title=\"$safeTitle\" data-type=\"$safeType\"$refAttr$uaAttr src=\"$safeUrl\"></video>"
        }
    }

    private fun looksLikeDirectPlayable(url: String): Boolean {
        val u = url.lowercase()
        return u.contains(".m3u8") || u.contains(".mp4") || u.contains(".mkv") || u.contains(".webm")
    }

    private fun looksLikeVideo(url: String): Boolean {
        val u = url.lowercase()
        return u.contains(".m3u8") || u.contains(".mp4") || u.contains(".mkv") || u.contains(".webm") ||
            u.contains("youtube.com") || u.contains("youtu.be") || u.contains("/embed/") || u.contains(".mp3")
    }

    private fun guessMediaType(url: String): String {
        val u = url.lowercase()
        return when {
            u.contains(".m3u8") || u.startsWith("data:application/x-mpegurl") -> "m3u8"
            u.contains(".mp4") -> "mp4"
            u.contains(".mp3") || u.contains(".m4a") -> "audio"
            u.contains("youtube.com") || u.contains("youtu.be") -> "youtube"
            else -> "video"
        }
    }
}
