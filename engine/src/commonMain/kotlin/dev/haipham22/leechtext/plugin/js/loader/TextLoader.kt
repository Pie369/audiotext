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

    override fun getScript(): String? = plugin.chapGetter

    override fun getLoaderType(): LoaderType = LoaderType.TEXT

    override fun processResult(
        result: Any?,
        url: String?,
    ): String? {
        if (!Response.isSuccess(result)) {
            val errorMsg = Response.getErrorMessage(result)
            log.add("[TextLoader] Error response: $errorMsg")
            return ""
        }

        val data = Response.getData(result) ?: return ""

        // 1. Mảng / List: Truyện tranh (mảng link ảnh) HOẶC Video tracks ([{title, data, type}])
        val items = extractItems(data)
        if (items != null) {
            return formatMediaList(items)
        }

        // 2. Map / Object: truyện chữ {body|content|text} hoặc video/audio {data|url|link|src}
        if (data is Map<*, *>) {
            val prose = listOf("body", "content", "text").firstNotNullOfOrNull { JSResponse.getString(data[it]) }
            if (!prose.isNullOrBlank()) return prose
            val mediaUrl = listOf("data", "url", "link", "src", "stream", "video").firstNotNullOfOrNull { JSResponse.getString(data[it]) }
            if (!mediaUrl.isNullOrBlank()) {
                val title = JSResponse.getString(data["title"]) ?: "Phát trực tiếp"
                val type = JSResponse.getString(data["type"]) ?: guessMediaType(mediaUrl)
                return formatMediaEntry(mediaUrl, title, type)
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
                val mediaType = explicitType ?: if (isVideoPlugin || looksLikeVideo(mediaUrl)) guessMediaType(mediaUrl) else "image"
                sb.append(formatMediaEntry(mediaUrl, title, mediaType)).append('\n')
            } else {
                val s = JSResponse.getString(item)?.trim().orEmpty()
                if (s.isEmpty()) continue
                val mediaType = if (isVideoPlugin || looksLikeVideo(s)) guessMediaType(s) else "image"
                sb.append(formatMediaEntry(s, "Server ${idx + 1}", mediaType)).append('\n')
            }
        }
        return sb.toString().trim()
    }

    private fun formatMediaEntry(
        url: String,
        title: String,
        type: String,
    ): String {
        val safeUrl = url.replace("\"", "&quot;")
        val safeTitle = title.replace("\"", "&quot;")
        val safeType = type.replace("\"", "&quot;")
        return if (type == "image") {
            "<img src=\"$safeUrl\" />"
        } else {
            "<video data-title=\"$safeTitle\" data-type=\"$safeType\" src=\"$safeUrl\"></video>"
        }
    }

    private fun looksLikeVideo(url: String): Boolean {
        val u = url.lowercase()
        return u.contains(".m3u8") || u.contains(".mp4") || u.contains(".mkv") || u.contains(".webm") ||
            u.contains("youtube.com") || u.contains("youtu.be") || u.contains("/embed/") || u.contains(".mp3")
    }

    private fun guessMediaType(url: String): String {
        val u = url.lowercase()
        return when {
            u.contains(".m3u8") -> "m3u8"
            u.contains(".mp4") -> "mp4"
            u.contains(".mp3") || u.contains(".m4a") -> "audio"
            u.contains("youtube.com") || u.contains("youtu.be") -> "youtube"
            else -> "video"
        }
    }
}
