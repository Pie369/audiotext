package dev.haipham22.leechtext.plugin.vbook

import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.HttpSpec
import dev.haipham22.leechtext.plugin.js.api.httpExecute
import dev.haipham22.leechtext.plugin.security.NetworkSecurityValidator
import dev.haipham22.leechtext.plugin.security.RegexSecurityValidator
import dev.haipham22.leechtext.plugin.security.SecurityValidationException
import dev.haipham22.leechtext.plugin.security.ZipSecurityValidator
import dev.haipham22.leechtext.plugin.vbook.exception.VBookPluginException
import dev.haipham22.leechtext.plugin.vbook.model.VBookPluginEntity
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.ZipIo
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.FileSystem
import okio.Path
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Extract + parse vBook plugin.zip (port từ PluginZipExtractor.java; P5.2c common —
 * zip qua ZipIo seam, download qua HttpEngine). ZIP Slip + ReDoS protection qua
 * security validators.
 */
class PluginZipExtractor(
    private val log: EngineLogger,
) {
    private val fs: FileSystem get() = FileSystem.SYSTEM

    /** Extract plugin từ local ZIP file. */
    @Suppress("ThrowsCount") // validation chain ở trust boundary — mỗi guard ném exception có message riêng cho UI
    fun extractFromZip(zipPath: Path): VBookPluginEntity {
        if (!fs.exists(zipPath)) {
            throw VBookPluginException("ZIP file not found: $zipPath")
        }

        // Validate ZIP security threats (sau existence check)
        try {
            ZipSecurityValidator.validateZipFile(zipPath, log)
        } catch (e: SecurityValidationException) {
            throw VBookPluginException("ZIP security validation failed: ${e.message}", e)
        }

        return try {
            extractZipInternal(zipPath)
        } catch (e: VBookPluginException) {
            throw e
        } catch (e: Exception) {
            throw VBookPluginException("Failed to extract plugin from: $zipPath", e)
        }
    }

    /** Download + extract plugin từ URL. */
    fun extractFromZip(zipUrl: String): VBookPluginEntity = try {
        // Download vào cache
        val cacheDir = EnginePaths.dataDir / "tools" / "plugins" / "vbook-cache"
        fs.createDirectories(cacheDir)

        val filename = extractFilenameFromUrl(zipUrl)
        val localZipPath = cacheDir / filename

        // Remove file cũ nếu có (forces fresh download)
        runCatching { if (fs.exists(localZipPath)) fs.delete(localZipPath) }

        downloadFile(zipUrl, localZipPath)
        log.debug("[extractFromZip] downloaded ${fs.metadataOrNull(localZipPath)?.size ?: 0} bytes → $localZipPath")
        extractFromZip(localZipPath)
    } catch (e: Exception) {
        throw VBookPluginException("Failed to download plugin from: $zipUrl", e)
    }

    /** Extraction logic nội bộ (ZipIo) — có ZIP Slip protection. */
    @Suppress("ThrowsCount") // validation chain ở trust boundary — mỗi guard ném exception có message riêng cho UI
    private fun extractZipInternal(zipFile: Path): VBookPluginEntity {
        // Validate entries chống path traversal (ZIP Slip)
        validateZipEntries(zipFile)

        // Hỗ trợ cả plugin.json ở root lẫn bọc trong 1 thư mục gốc (vd myplugin/plugin.json)
        val entries = ZipIo.entries(zipFile, log)
        val pluginJsonEntry =
            entries.firstOrNull { !it.isDirectory && it.name == "plugin.json" }
                ?: entries.firstOrNull { !it.isDirectory && it.name.endsWith("/plugin.json") && it.name.count { c -> c == '/' } == 1 }
                ?: throw VBookPluginException("plugin.json not found in ZIP")
        val rootPrefix = pluginJsonEntry.name.substringBefore("plugin.json")

        val pluginJson =
            extractEntryAsString(zipFile, pluginJsonEntry.name)
                ?: throw VBookPluginException("plugin.json not found in ZIP")

        // Parse plugin.json → entity
        val entity = parsePluginMetadata(pluginJson)

        // Plugin mã hóa (repo bên thứ 3 flag metadata "encrypt": true) — script là
        // ciphertext, execute làm JS chỉ ra ReferenceError rác. Chặn tại install.
        val encryptFlag =
            runCatching {
                Json.parseToJsonElement(pluginJson).jsonObject["metadata"]
                    ?.jsonObject?.get("encrypt")?.jsonPrimitive?.booleanOrNull
            }.getOrNull()
        if (encryptFlag == true) {
            throw VBookPluginException("Encrypted plugin (encrypt: true) — decrypt not supported", code = "encrypted")
        }

        // Validate regex pattern từ metadata (các plugin TTS / Công cụ / AI không có regexp)
        entity.regexp?.takeIf { it.isNotBlank() }?.let { validateRegexPattern(it) }

        // Extract scripts từ src/ (hỗ trợ cả file con trong src/lib/...)
        val scriptContents = extractScripts(zipFile, rootPrefix)
        entity.scriptContents = scriptContents

        // Extract icon.png
        extractIconAsBase64(zipFile, rootPrefix)?.let { entity.iconBase64 = it }

        // Set raw metadata
        entity.rawMetadata = pluginJson

        // Validate required scripts (hỗ trợ cả plugin chỉ có home/detail/gen/toc/chap)
        if (scriptContents.isEmpty()) {
            throw VBookPluginException("Plugin must have at least one script in src/")
        }

        return entity
    }

    /** Validate ZIP entries chống ZIP Slip. */
    private fun validateZipEntries(zip: Path) {
        try {
            for (entry in ZipIo.entries(zip, log)) {
                ZipSecurityValidator.validateEntryName(entry.name)
            }
        } catch (e: SecurityValidationException) {
            throw VBookPluginException("ZIP entry validation failed", e)
        } catch (e: Exception) {
            throw VBookPluginException("Failed to validate ZIP entries", e)
        }
    }

    /** Validate regex pattern chống ReDoS. */
    private fun validateRegexPattern(regex: String) {
        try {
            RegexSecurityValidator.validateRegex(regex)
        } catch (e: SecurityValidationException) {
            throw VBookPluginException("Regex validation failed", e)
        }
    }

    /** Parse plugin.json metadata → entity. */
    private fun parsePluginMetadata(json: String): VBookPluginEntity = try {
        val root = Json.parseToJsonElement(json).jsonObject
        val entity =
            VBookPluginEntity(
                scripts = HashMap(),
                scriptContents = HashMap(),
            )

        // Metadata section
        (root["metadata"] as? JsonObject)?.let { metadata ->
            entity.name = getString(metadata, "name")
            entity.author = getString(metadata, "author")
            entity.version = getInt(metadata, "version")
            entity.source = getString(metadata, "source")
            entity.regexp = getString(metadata, "regexp")
            entity.description = getString(metadata, "description")
            // Một số plugin vBook (vd Cứu Truyện) viết nhầm "local" thay vì "locale"
            entity.locale = getString(metadata, "locale") ?: getString(metadata, "local")
            entity.type = getString(metadata, "type")
            entity.language = getString(metadata, "language")
            entity.priority = getInt(metadata, "priority")
            entity.tag = getString(metadata, "tag")
        }

        // Script section (file references)
        (root["script"] as? JsonObject)?.let { scripts ->
            val scriptMap = HashMap<String, String>()
            for ((key, value) in scripts) {
                scriptMap[key] = value.jsonPrimitive.content
            }
            entity.scripts = scriptMap
        }

        // Config section (vBook extension-api) — key → spec cho UI + JS injection
        (root["config"] as? JsonObject)?.let { config ->
            for ((key, specJson) in config) {
                val spec = specJson as? JsonObject ?: continue
                entity.config[key] =
                    dev.haipham22.leechtext.plugin.vbook.model.VBookConfigSpec(
                        title = getString(spec, "title"),
                        subtitle = getString(spec, "subtitle"),
                        default = getString(spec, "default"),
                        values = (spec["values"] as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList(),
                        mode = getString(spec, "mode"),
                        format = getString(spec, "format"),
                    )
            }
        }

        entity
    } catch (e: SerializationException) {
        throw VBookPluginException("Failed to parse plugin.json", e)
    }

    /** Extract mọi file .js trong src/ (kể cả thư mục con như src/lib/crypto.js). */
    private fun extractScripts(
        zip: Path,
        rootPrefix: String = "",
    ): MutableMap<String, String> {
        val scripts = HashMap<String, String>()
        val srcPrefix = "${rootPrefix}src/"

        for (entry in ZipIo.entries(zip, log)) {
            if (entry.isDirectory) continue
            if (!entry.name.startsWith(srcPrefix) || !entry.name.endsWith(".js")) continue
            val relative = entry.name.removePrefix(srcPrefix)
            if (relative.isEmpty()) continue
            val scriptKey = relative.removeSuffix(".js")
            val content = extractEntryAsString(zip, entry.name)
            if (content != null) {
                scripts[scriptKey] = content
            }
        }

        return scripts
    }

    /** Extract icon.png → base64 data URI. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun extractIconAsBase64(
        zip: Path,
        rootPrefix: String = "",
    ): String? {
        return try {
            val iconEntry = "${rootPrefix}icon.png"
            if (ZipIo.entries(zip, log).any { it.name == iconEntry && !it.isDirectory }) {
                val bytes = ZipIo.readEntry(zip, iconEntry, log) ?: return null
                val base64 = Base64.encode(bytes)
                "data:image/png;base64,$base64"
            } else {
                null
            }
        } catch (e: Exception) {
            // Icon optional — log nhưng không fail
            log.add("Failed to extract icon (non-critical): ${e.message}")
            null
        }
    }

    /** Extract một entry từ ZIP thành string. */
    private fun extractEntryAsString(
        zip: Path,
        entryName: String,
    ): String? = ZipIo.readEntry(zip, entryName, log)?.decodeToString()

    /** Chuẩn hóa link GitHub `/blob/` thành link raw tải thẳng file .zip (nhiều repo vBook dán link blob). */
    private fun normalizeDownloadUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val blobMatch = Regex("""^https://github\.com/([^/]+)/([^/]+)/blob/(.+)$""").matchEntire(trimmed)
        if (blobMatch != null) {
            val owner = blobMatch.groupValues[1]
            val repo = blobMatch.groupValues[2]
            val rest = blobMatch.groupValues[3].substringBefore("?")
            return "https://raw.githubusercontent.com/$owner/$repo/$rest"
        }
        return trimmed
    }

    /** Download file từ URL xuống local path với security validation. */
    @Suppress("ThrowsCount") // validation chain ở trust boundary — mỗi guard ném exception có message riêng cho UI
    private fun downloadFile(
        url: String,
        destPath: Path,
    ) {
        val downloadUrl = normalizeDownloadUrl(url)
        // Validate URL trước khi download
        try {
            NetworkSecurityValidator.validateUrl(downloadUrl)
        } catch (e: SecurityValidationException) {
            throw VBookPluginException("URL validation failed: ${e.message}", e)
        }

        val result =
            try {
                httpExecute(HttpSpec(method = "GET", url = downloadUrl), log)
            } catch (e: Exception) {
                throw VBookPluginException("Download failed: ${downloadUrl.take(120)}", e)
            }

        if (result.code !in 200..299) {
            throw VBookPluginException("HTTP ${result.code} khi tải plugin: ${downloadUrl.take(120)}")
        }

        // Validate response headers — nếu body có chữ ký ZIP hợp lệ (PK\x03\x04) thì chấp nhận dù mirror trả Content-Type chung
        val hasZipMagic =
            result.body.size >= 4 &&
                result.body[0] == 0x50.toByte() &&
                result.body[1] == 0x4B.toByte()
        val contentType =
            result.headers["Content-Type"]
                ?: result.headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
        try {
            NetworkSecurityValidator.validateResponse(if (hasZipMagic) null else contentType, result.body.size.toLong())
        } catch (e: SecurityValidationException) {
            throw VBookPluginException("Response validation failed: ${e.message}", e)
        }

        // Download vào temp file trước, atomic move từ temp → dest
        val tempPath = destPath.parent?.resolve(destPath.name + ".tmp") ?: destPath
        try {
            tempPath.parent?.let { fs.createDirectories(it) }
            fs.write(tempPath) { write(result.body) }
            fs.atomicMove(tempPath, destPath)
        } catch (e: Exception) {
            // Cleanup temp file khi fail
            runCatching { if (fs.exists(tempPath)) fs.delete(tempPath) }
            throw e
        }
    }

    /** Tên file cache an toàn trên mọi OS (bỏ `?raw=true`, `#`, ký tự cấm Windows, kèm hash tránh đụng). */
    private fun extractFilenameFromUrl(url: String): String {
        val cleanPath = url.substringBefore("?").substringBefore("#")
        val rawName = cleanPath.substringAfterLast("/").ifBlank { "plugin.zip" }
        val safeBase = rawName.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(48)
        val suffix = url.hashCode().toUInt().toString(16)
        val ensuredZip = if (safeBase.endsWith(".zip", ignoreCase = true)) safeBase.removeSuffix(".zip") else safeBase
        return "${ensuredZip}_$suffix.zip"
    }
}

// Helper JSON parsing

private fun getString(
    obj: JsonObject,
    name: String,
): String? = (obj[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

private fun getInt(
    obj: JsonObject,
    name: String,
): Int? = (obj[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.toIntOrNull()
