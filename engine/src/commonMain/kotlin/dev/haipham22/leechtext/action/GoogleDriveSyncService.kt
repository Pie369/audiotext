package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.HttpSpec
import dev.haipham22.leechtext.plugin.js.api.httpExecute
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.SettingsRepository
import dev.haipham22.leechtext.util.nowMillis
import dev.haipham22.leechtext.util.sha256Hex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okio.FileSystem
import kotlin.random.Random

/** Một bản sao lưu trên Google Drive. */
data class DriveBackupEntry(
    val id: String,
    val name: String,
    val createdTime: String,
    val sizeBytes: Long,
)

/** Kết quả trao đổi mã OAuth Google. */
data class GoogleTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val email: String,
)

/**
 * Dịch vụ Đồng bộ & Sao lưu Google Drive (Drive REST API v3 + OAuth 2.0 PKCE) — 100% KMP commonMain.
 * Dùng [httpExecute] nên hoạt động đồng bộ trên cả Windows (OkHttp) và iOS (NSURLSession).
 */
object GoogleDriveSyncService {
    private val json = Json { ignoreUnknownKeys = true }
    private val fs: FileSystem get() = FileSystem.SYSTEM

    const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/userinfo.email"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo"
    private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
    private const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"
    private const val BACKUP_FOLDER_NAME = "Audiotext Backups"

    /** Sinh code_verifier ngẫu nhiên chuẩn RFC 7636 (64 ký tự an toàn URL). */
    fun generateCodeVerifier(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val rng = Random(nowMillis() xor 0x5A17E9L)
        return buildString(64) {
            repeat(64) { append(alphabet[rng.nextInt(alphabet.length)]) }
        }
    }

    /** Tính code_challenge = BASE64URL(SHA256(verifier)) theo RFC 7636. */
    fun computeCodeChallenge(verifier: String): String {
        val hex = sha256Hex(verifier.encodeToByteArray())
        val bytes = ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        return base64UrlNoPad(bytes)
    }

    /** Tạo URL đăng nhập OAuth Google kèm PKCE S256. */
    fun buildAuthUrl(
        clientId: String,
        redirectUri: String,
        codeChallenge: String,
    ): String {
        val params =
            listOf(
                "client_id" to clientId.trim(),
                "redirect_uri" to redirectUri,
                "response_type" to "code",
                "scope" to DRIVE_SCOPE,
                "access_type" to "offline",
                "prompt" to "select_account consent",
                "code_challenge" to codeChallenge,
                "code_challenge_method" to "S256",
            ).joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
        return "https://accounts.google.com/o/oauth2/v2/auth?$params"
    }

    /** Đổi authorization code lấy access_token + refresh_token + email người dùng. */
    fun exchangeAuthCode(
        code: String,
        clientId: String,
        clientSecret: String,
        redirectUri: String,
        codeVerifier: String,
        log: EngineLogger,
    ): GoogleTokenResponse {
        val formPairs =
            mutableListOf(
                "code" to code.trim(),
                "client_id" to clientId.trim(),
                "redirect_uri" to redirectUri,
                "grant_type" to "authorization_code",
                "code_verifier" to codeVerifier,
            )
        if (clientSecret.isNotBlank()) {
            formPairs.add("client_secret" to clientSecret.trim())
        }
        val bodyStr = formPairs.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = TOKEN_URL,
                    body = bodyStr.encodeToByteArray(),
                    bodyContentType = "application/x-www-form-urlencoded",
                ),
                log,
            )
        val bodyText = res.body.decodeToString()
        if (res.code !in 200..299) {
            error("Google OAuth lỗi (${res.code}): ${extractError(bodyText)}")
        }
        val obj = json.parseToJsonElement(bodyText).jsonObject
        val access = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (access.isBlank()) error("Google không trả về access_token")
        val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3500L
        val expiresAt = nowMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L
        val email = fetchUserEmail(access, log)
        return GoogleTokenResponse(access, refresh, expiresAt, email)
    }

    /** Xác thực trực tiếp bằng Access Token (hỗ trợ đăng nhập nhanh / OAuth Playground). */
    fun verifyAccessToken(
        accessToken: String,
        log: EngineLogger,
    ): String {
        val email = fetchUserEmail(accessToken.trim(), log)
        if (email.isBlank()) error("Token không hợp lệ hoặc đã hết hạn")
        return email
    }

    private fun fetchUserEmail(
        accessToken: String,
        log: EngineLogger,
    ): String {
        val res =
            httpExecute(
                HttpSpec(
                    method = "GET",
                    url = USERINFO_URL,
                    headers = mapOf("Authorization" to "Bearer $accessToken"),
                ),
                log,
            )
        if (res.code !in 200..299) return ""
        return runCatching {
            json.parseToJsonElement(res.body.decodeToString()).jsonObject["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
        }.getOrDefault("")
    }

    /** Trả về access_token còn hạn; tự động refresh bằng refresh_token nếu sắp hết hạn. */
    fun ensureValidAccessToken(log: EngineLogger): String {
        val s = SettingsRepository.load()
        val now = nowMillis()
        if (s.googleAccessToken.isNotBlank() && (s.googleTokenExpiry == 0L || now < s.googleTokenExpiry)) {
            return s.googleAccessToken
        }
        if (s.googleRefreshToken.isBlank() || s.googleClientId.isBlank()) {
            if (s.googleAccessToken.isNotBlank()) return s.googleAccessToken
            error("Chưa đăng nhập tài khoản Google Drive")
        }
        val formPairs =
            mutableListOf(
                "client_id" to s.googleClientId.trim(),
                "refresh_token" to s.googleRefreshToken.trim(),
                "grant_type" to "refresh_token",
            )
        if (s.googleClientSecret.isNotBlank()) {
            formPairs.add("client_secret" to s.googleClientSecret.trim())
        }
        val bodyStr = formPairs.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = TOKEN_URL,
                    body = bodyStr.encodeToByteArray(),
                    bodyContentType = "application/x-www-form-urlencoded",
                ),
                log,
            )
        val text = res.body.decodeToString()
        if (res.code !in 200..299) {
            error("Làm mới phiên Google thất bại (${res.code}): ${extractError(text)}")
        }
        val obj = json.parseToJsonElement(text).jsonObject
        val newAccess = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (newAccess.isBlank()) error("Không lấy được access_token mới từ Google")
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3500L
        val newExpiry = nowMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L
        SettingsRepository.save(s.copy(googleAccessToken = newAccess, googleTokenExpiry = newExpiry))
        return newAccess
    }

    /** Tìm hoặc tạo thư mục "Audiotext Backups" trên Google Drive. */
    private fun findOrCreateBackupFolder(
        token: String,
        log: EngineLogger,
    ): String {
        val q = "name='$BACKUP_FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val listRes =
            httpExecute(
                HttpSpec(
                    method = "GET",
                    url = "$DRIVE_FILES_URL?q=${urlEncode(q)}&fields=files(id,name)&pageSize=5",
                    headers = mapOf("Authorization" to "Bearer $token"),
                ),
                log,
            )
        if (listRes.code in 200..299) {
            val files =
                runCatching {
                    json.parseToJsonElement(listRes.body.decodeToString()).jsonObject["files"]?.jsonArray
                }.getOrNull()
            val existingId = files?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
            if (!existingId.isNullOrBlank()) return existingId
        }
        val metaJson =
            JsonObject(
                mapOf(
                    "name" to JsonPrimitive(BACKUP_FOLDER_NAME),
                    "mimeType" to JsonPrimitive("application/vnd.google-apps.folder"),
                ),
            ).toString()
        val createRes =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = "$DRIVE_FILES_URL?fields=id",
                    headers = mapOf("Authorization" to "Bearer $token"),
                    body = metaJson.encodeToByteArray(),
                    bodyContentType = "application/json; charset=UTF-8",
                ),
                log,
            )
        val createText = createRes.body.decodeToString()
        if (createRes.code !in 200..299) {
            error("Không tạo được thư mục trên Google Drive (${createRes.code}): ${extractError(createText)}")
        }
        return json.parseToJsonElement(createText).jsonObject["id"]?.jsonPrimitive?.contentOrNull
            ?: error("Google Drive không trả về ID thư mục sao lưu")
    }

    /** Sao lưu tủ sách, tiện ích, cài đặt và lịch sử đọc lên Google Drive (không gồm chương đã tải). */
    fun backupToDrive(log: EngineLogger): BackupStats {
        val token = ensureValidAccessToken(log)
        val folderId = findOrCreateBackupFolder(token, log)
        val tmpZip = EnginePaths.dataDir / "gdrive-upload-tmp.zip"
        try {
            val stats = BackupService.exportBackup(tmpZip, includeChapters = false, log = log)
            val zipBytes = fs.read(tmpZip) { readByteArray() }
            val fileName = "audiotext-backup-${nowMillis()}.zip"
            val boundary = "audiotext_boundary_${nowMillis()}"
            val metaJson =
                JsonObject(
                    mapOf(
                        "name" to JsonPrimitive(fileName),
                        "parents" to JsonArray(listOf(JsonPrimitive(folderId))),
                    ),
                ).toString()

            val headerPart =
                (
                    "--$boundary\r\n" +
                        "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
                        "$metaJson\r\n" +
                        "--$boundary\r\n" +
                        "Content-Type: application/zip\r\n\r\n"
                    ).encodeToByteArray()
            val footerPart = "\r\n--$boundary--".encodeToByteArray()
            val multipartBody = ByteArray(headerPart.size + zipBytes.size + footerPart.size)
            headerPart.copyInto(multipartBody, 0)
            zipBytes.copyInto(multipartBody, headerPart.size)
            footerPart.copyInto(multipartBody, headerPart.size + zipBytes.size)

            val upRes =
                httpExecute(
                    HttpSpec(
                        method = "POST",
                        url = DRIVE_UPLOAD_URL,
                        headers = mapOf("Authorization" to "Bearer $token"),
                        body = multipartBody,
                        bodyContentType = "multipart/related; boundary=$boundary",
                    ),
                    log,
                )
            if (upRes.code !in 200..299) {
                error("Tải lên Google Drive thất bại (${upRes.code}): ${extractError(upRes.body.decodeToString())}")
            }

            // Dọn các bản sao lưu cũ vượt quá syncKeepCount
            val cur = SettingsRepository.load()
            pruneOldBackups(token, folderId, cur.syncKeepCount.coerceIn(1, 20), log)
            SettingsRepository.save(cur.copy(syncLastBackupTime = nowMillis()))
            log.add("[GDrive] Uploaded $fileName (${zipBytes.size} bytes)")
            return stats
        } finally {
            runCatching { if (fs.exists(tmpZip)) fs.delete(tmpZip) }
        }
    }

    /** Liệt kê danh sách bản sao lưu hiện có trên Google Drive (mới nhất đứng đầu). */
    fun listBackups(log: EngineLogger): List<DriveBackupEntry> {
        val token = ensureValidAccessToken(log)
        val folderId = findOrCreateBackupFolder(token, log)
        val q = "'$folderId' in parents and trashed=false and mimeType!='application/vnd.google-apps.folder'"
        val res =
            httpExecute(
                HttpSpec(
                    method = "GET",
                    url = "$DRIVE_FILES_URL?q=${urlEncode(q)}&orderBy=createdTime%20desc&fields=files(id,name,createdTime,size)&pageSize=30",
                    headers = mapOf("Authorization" to "Bearer $token"),
                ),
                log,
            )
        if (res.code !in 200..299) {
            error("Không tải được danh sách bản sao lưu (${res.code}): ${extractError(res.body.decodeToString())}")
        }
        val files = json.parseToJsonElement(res.body.decodeToString()).jsonObject["files"]?.jsonArray ?: return emptyList()
        return files.mapNotNull { elem ->
            val o = elem.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: id
            val created = o["createdTime"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val size = o["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            DriveBackupEntry(id = id, name = name, createdTime = created, sizeBytes = size)
        }
    }

    /** Khôi phục bản sao lưu mới nhất (hoặc theo [fileId]) từ Google Drive, giữ nguyên phiên đăng nhập hiện tại. */
    fun restoreFromDrive(
        fileId: String? = null,
        log: EngineLogger,
    ): BackupStats {
        val token = ensureValidAccessToken(log)
        val targetId = fileId ?: listBackups(log).firstOrNull()?.id ?: error("Chưa có bản sao lưu nào trên Google Drive")
        val dlRes =
            httpExecute(
                HttpSpec(
                    method = "GET",
                    url = "$DRIVE_FILES_URL/$targetId?alt=media",
                    headers = mapOf("Authorization" to "Bearer $token"),
                ),
                log,
            )
        if (dlRes.code !in 200..299 || dlRes.body.isEmpty()) {
            error("Tải bản sao lưu từ Google Drive thất bại (${dlRes.code})")
        }
        val currentAuth = SettingsRepository.load()
        val tmpZip = EnginePaths.dataDir / "gdrive-restore-tmp.zip"
        try {
            tmpZip.parent?.let { fs.createDirectories(it) }
            fs.write(tmpZip) { write(dlRes.body) }
            val stats = BackupService.importBackup(tmpZip, log)
            // Giữ lại phiên đăng nhập Google hiện tại để người dùng không bị đăng xuất sau khi khôi phục
            val restored = SettingsRepository.load()
            SettingsRepository.save(
                restored.copy(
                    googleClientId = currentAuth.googleClientId.ifBlank { restored.googleClientId },
                    googleClientSecret = currentAuth.googleClientSecret.ifBlank { restored.googleClientSecret },
                    googleAccessToken = currentAuth.googleAccessToken.ifBlank { restored.googleAccessToken },
                    googleRefreshToken = currentAuth.googleRefreshToken.ifBlank { restored.googleRefreshToken },
                    googleTokenExpiry = if (currentAuth.googleTokenExpiry > 0L) currentAuth.googleTokenExpiry else restored.googleTokenExpiry,
                    googleUserEmail = currentAuth.googleUserEmail.ifBlank { restored.googleUserEmail },
                    syncLastBackupTime = nowMillis(),
                ),
            )
            log.add("[GDrive] Restored backup $targetId (${stats.books} books, ${stats.plugins} plugins)")
            return stats
        } finally {
            runCatching { if (fs.exists(tmpZip)) fs.delete(tmpZip) }
        }
    }

    private fun pruneOldBackups(
        token: String,
        folderId: String,
        keepCount: Int,
        log: EngineLogger,
    ) {
        runCatching {
            val q = "'$folderId' in parents and trashed=false and mimeType!='application/vnd.google-apps.folder'"
            val res =
                httpExecute(
                    HttpSpec(
                        method = "GET",
                        url = "$DRIVE_FILES_URL?q=${urlEncode(q)}&orderBy=createdTime%20desc&fields=files(id)&pageSize=50",
                        headers = mapOf("Authorization" to "Bearer $token"),
                    ),
                    log,
                )
            if (res.code !in 200..299) return
            val files = json.parseToJsonElement(res.body.decodeToString()).jsonObject["files"]?.jsonArray ?: return
            if (files.size <= keepCount) return
            for (i in keepCount until files.size) {
                val id = files[i].jsonObject["id"]?.jsonPrimitive?.contentOrNull ?: continue
                httpExecute(
                    HttpSpec(
                        method = "DELETE",
                        url = "$DRIVE_FILES_URL/$id",
                        headers = mapOf("Authorization" to "Bearer $token"),
                    ),
                    log,
                )
            }
        }
    }

    private fun extractError(body: String): String = runCatching {
        val obj = json.parseToJsonElement(body).jsonObject
        obj["error_description"]?.jsonPrimitive?.contentOrNull
            ?: obj["error"]?.let { e ->
                if (e is JsonObject) e["message"]?.jsonPrimitive?.contentOrNull else e.jsonPrimitive.contentOrNull
            }
            ?: body.take(180)
    }.getOrDefault(body.take(180))

    private fun urlEncode(s: String): String {
        val bytes = s.encodeToByteArray()
        val hex = "0123456789ABCDEF"
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                ) {
                    append(c.toChar())
                } else {
                    append('%')
                    append(hex[(c shr 4) and 0x0F])
                    append(hex[c and 0x0F])
                }
            }
        }
    }

    private fun base64UrlNoPad(input: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val out = StringBuilder((input.size * 4 + 2) / 3)
        var i = 0
        while (i < input.size) {
            val b0 = input[i++].toInt() and 0xFF
            val has1 = i < input.size
            val b1 = if (has1) input[i++].toInt() and 0xFF else 0
            val has2 = i < input.size
            val b2 = if (has2) input[i++].toInt() and 0xFF else 0
            out.append(table[(b0 shr 2) and 0x3F])
            out.append(table[((b0 shl 4) or (b1 shr 4)) and 0x3F])
            if (has1) out.append(table[((b1 shl 2) or (b2 shr 6)) and 0x3F])
            if (has2) out.append(table[b2 and 0x3F])
        }
        return out.toString()
    }
}
