package dev.haipham22.leechtext.plugin.js.loader

import dev.haipham22.leechtext.entities.ChapterEntity
import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.JSList
import dev.haipham22.leechtext.plugin.js.api.JsValueBridge

/**
 * Loader mục lục (port từ loader/ListLoader.java; P5.2c: kết quả normalized —
 * List (JS array), Map (array-like length/ids), JSList, Kotlin List).
 */
class ListLoader private constructor(
    log: EngineLogger,
    plugin: PluginEntity,
) : AbstractLoader<List<ChapterEntity>>(log, plugin) {
    companion object {
        fun with(
            plugin: PluginEntity,
            log: EngineLogger,
        ): ListLoader = ListLoader(log, plugin)
    }

    override fun getScript(): String? = plugin.tocGetter

    override fun getLoaderType(): LoaderType = LoaderType.LIST

    override fun processResult(
        result: Any?,
        url: String?,
    ): List<ChapterEntity> {
        log.add("[ListLoader] Loading chapters from: $url")
        log.add("[ListLoader] Result type: ${result?.let { it::class.simpleName }}")

        // Check Response wrapper (vBooks compatibility)
        if (!Response.isSuccess(result)) {
            val errorMsg = Response.getErrorMessage(result)
            log.add("[ListLoader] Error response: $errorMsg")
            return ArrayList()
        }

        val data = Response.getData(result)
        val data2 = Response.getData2(result)

        // Dual data response (pagination token)
        if (data2 != null) {
            val nextPageToken = JSResponse.getString(data2)
            if (nextPageToken != null) {
                log.add("[ListLoader] Next page token: $nextPageToken")
            }
        }

        val fallbackBase =
            plugin.source?.takeIf { it.isNotBlank() }?.trimEnd('/')
                ?: url?.let { dev.haipham22.leechtext.util.parseBaseUrl(it) }?.trimEnd('/')
        val chapters = extractChapterList(data, fallbackBase)
        log.add("[ListLoader] Extracted ${chapters.size} chapters")
        return chapters
    }

    private fun extractChapterList(
        result: Any?,
        fallbackBase: String?,
    ): List<ChapterEntity> {
        val chapterList = ArrayList<ChapterEntity>()
        try {
            when {
                result is List<*> -> {
                    collectList(result, chapterList, fallbackBase)
                }

                result is Map<*, *> -> {
                    collectMap(result, chapterList, fallbackBase)
                }

                result is JSList -> {
                    collectJSList(result, chapterList, fallbackBase)
                }

                JsValueBridge.sizeOf(result) >= 0 -> {
                    collectEngineArray(result, chapterList, fallbackBase)
                }

                else -> {
                    log.add("[ListLoader] Unknown result type: ${result?.let { it::class.simpleName }}")
                }
            }
            log.add("[ListLoader] Extraction complete: ${chapterList.size} chapters found")
        } catch (e: Exception) {
            log.add("Error parsing chapter list: ${e.message}")
        }
        return chapterList
    }

    /** Engine array (JVM NativeArray tràn qua) — index tuần tự 0..length. */
    private fun collectEngineArray(
        result: Any?,
        out: ArrayList<ChapterEntity>,
        fallbackBase: String?,
    ) {
        val size = JsValueBridge.sizeOf(result)
        log.add("[ListLoader] Result is engine array, size: $size")
        for (i in 0 until size) {
            extractChapter(JsValueBridge.itemAt(result, i), i, fallbackBase)?.let {
                out.add(it)
            }
        }
    }

    /** Object với custom iterator — check property 'length' (array-like), fallback numeric ids. */
    private fun collectMap(
        result: Map<*, *>,
        out: ArrayList<ChapterEntity>,
        fallbackBase: String?,
    ) {
        val lengthProp = result["length"]
        if (lengthProp is Number) {
            val size = lengthProp.toInt()
            log.add("[ListLoader] Result has 'length' property: $size")
            for (i in 0 until size) {
                extractChapter(result[i], i, fallbackBase)?.let {
                    out.add(it)
                }
            }
        } else {
            log.add(
                "[ListLoader] Result is object without numeric length -" +
                    " checking individual properties",
            )
            // Iterate qua property numeric ids
            for (id in result.keys) {
                val index = id.toString().toIntOrNull() ?: continue
                extractChapter(result[id], index, fallbackBase)?.let {
                    out.add(it)
                }
            }
        }
    }

    private fun collectJSList(
        result: JSList,
        out: ArrayList<ChapterEntity>,
        fallbackBase: String?,
    ) {
        val size = result.size
        log.add("[ListLoader] Result is JSList, size: $size")
        for (i in 0 until size) {
            extractChapter(result[i], i, fallbackBase)?.let { out.add(it) }
        }
    }

    private fun collectList(
        result: List<*>,
        out: ArrayList<ChapterEntity>,
        fallbackBase: String?,
    ) {
        log.add("[ListLoader] Result is List, size: ${result.size}")
        result.forEachIndexed { i, item ->
            extractChapter(item, i, fallbackBase)?.let { out.add(it) }
        }
    }

    private fun resolveChapterUrl(
        rawUrl: String,
        host: String?,
        fallbackBase: String?,
    ): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return trimmed
        }
        if (trimmed.startsWith("//")) return "https:$trimmed"
        val base = (host?.takeIf { it.isNotBlank() } ?: fallbackBase)?.trimEnd('/') ?: return trimmed
        return if (trimmed.startsWith("/")) "$base$trimmed" else "$base/$trimmed"
    }

    private fun extractChapter(
        chapterValue: Any?,
        index: Int,
        fallbackBase: String?,
    ): ChapterEntity? {
        if (chapterValue == null) return null

        val entity = ChapterEntity(id = index)

        if (chapterValue is Map<*, *>) {
            // Bỏ qua item phân nhóm server (vd kkphim trả {name: "Vietsub", type: "section"} không có url)
            val itemType = JSResponse.getString(chapterValue["type"])
            if (itemType.equals("section", ignoreCase = true) && chapterValue["url"] == null && chapterValue["link"] == null) {
                return null
            }
            JSResponse.getString(chapterValue["name"])?.let {
                entity.name = it
            }
            val chapHost = JSResponse.getString(chapterValue["host"])
            val chapUrl =
                JSResponse.getString(chapterValue["url"])
                    ?: JSResponse.getString(chapterValue["link"])
                    ?: JSResponse.getString(chapterValue["data"])
            chapUrl?.let { entity.url = resolveChapterUrl(it, chapHost, fallbackBase) }
        } else {
            // String format — chỉ có name
            JSResponse.getString(chapterValue)?.let { entity.name = it }
        }

        return entity
    }
}
