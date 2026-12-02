package dev.haipham22.leechtext.ui.settings

import dev.haipham22.leechtext.AppInfo
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.SettingsRepository
import dev.haipham22.leechtext.util.httpGetRaw
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.FileSystem

/** Release mới nhất trên GitHub — tag đã bỏ prefix "v". */
data class Release(
    val version: String,
    val url: String,
    val msiAssetApiUrl: String? = null,
    val msiAssetName: String? = null,
)

/**
 * Kiểm tra & tải bản cập nhật từ GitHub releases/latest (mặc định Pie369/audiotext).
 * Hỗ trợ cả repo private nếu người dùng nhập GitHub Personal Access Token trong Cài đặt.
 * [latest] và [downloadMsi] là blocking HTTP — caller tự bọc withContext(IoDispatcher).
 */
object UpdateCheck {
    /** GET releases/latest; null khi lỗi mạng/throttle/parse/thiếu token repo private. */
    fun latest(log: EngineLogger): Release? = runCatching {
        val settings = SettingsRepository.load()
        val repo = settings.githubRepo.trim().ifBlank { "Pie369/audiotext" }
        val token = settings.githubToken.trim()
        val headers =
            buildMap {
                put("Accept", "application/vnd.github+json")
                put("User-Agent", "LeechText/${AppInfo.VERSION}")
                if (token.isNotEmpty()) put("Authorization", "Bearer $token")
            }
        val res =
            httpGetRaw(
                url = "https://api.github.com/repos/$repo/releases/latest",
                headers = headers,
                log = log,
            )
        if (res.code !in 200..299) {
            log.add("[UpdateCheck] HTTP ${res.code} for $repo")
            return@runCatching null
        }
        val obj = Json.parseToJsonElement(res.body.decodeToString()).jsonObject
        val tag = obj["tag_name"]?.jsonPrimitive?.content ?: return@runCatching null
        val url = obj["html_url"]?.jsonPrimitive?.content ?: return@runCatching null
        val assets = obj["assets"]?.jsonArray.orEmpty()
        val msiAsset =
            assets.firstOrNull { el ->
                val name = el.jsonObject["name"]?.jsonPrimitive?.content.orEmpty()
                name.endsWith(".msi", ignoreCase = true)
            }?.jsonObject
        Release(
            version = tag.removePrefix("v"),
            url = url,
            msiAssetApiUrl = msiAsset?.get("url")?.jsonPrimitive?.content,
            msiAssetName = msiAsset?.get("name")?.jsonPrimitive?.content,
        )
    }.getOrNull()

    /**
     * Tải file .msi từ GitHub Release (hỗ trợ repo private qua Bearer token + Accept: application/octet-stream).
     * Trả về đường dẫn file .msi đã tải về.
     */
    fun downloadMsi(
        release: Release,
        log: EngineLogger,
    ): String {
        val apiUrl = release.msiAssetApiUrl ?: error("Bản phát hành không có file .msi")
        val token = SettingsRepository.load().githubToken.trim()
        val headers =
            buildMap {
                put("Accept", "application/octet-stream")
                put("User-Agent", "LeechText/${AppInfo.VERSION}")
                if (token.isNotEmpty()) put("Authorization", "Bearer $token")
            }
        val res =
            httpGetRaw(
                url = apiUrl,
                headers = headers,
                log = log,
            )
        require(res.code in 200..299 && res.body.isNotEmpty()) { "Tải bản cập nhật lỗi HTTP ${res.code}" }
        val fileName = release.msiAssetName?.takeIf { it.endsWith(".msi", ignoreCase = true) } ?: "leechtext-${release.version}.msi"
        val outPath = EnginePaths.dataDir / "updates" / fileName
        outPath.parent?.let { FileSystem.SYSTEM.createDirectories(it) }
        FileSystem.SYSTEM.write(outPath) { write(res.body) }
        return outPath.toString()
    }

    /** So per-segment số học ("1.10.0" > "1.9.1"); segment thiếu = 0; tag rác → false. */
    fun isNewer(
        cur: String,
        tag: String,
    ): Boolean {
        val a = segments(cur) ?: return false
        val b = segments(tag) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x < y
        }
        return false
    }

    private fun segments(version: String): List<Int>? {
        val parts = version.trim().removePrefix("v").split('.')
        return if (parts.all { it.toIntOrNull() != null }) parts.map { it.toInt() } else null
    }
}
