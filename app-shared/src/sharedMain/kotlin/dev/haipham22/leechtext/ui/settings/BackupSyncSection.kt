package dev.haipham22.leechtext.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.action.BackupService
import dev.haipham22.leechtext.action.DriveBackupEntry
import dev.haipham22.leechtext.action.GoogleDriveSyncService
import dev.haipham22.leechtext.di.engineLoggerFromKoin
import dev.haipham22.leechtext.ui.IS_IOS
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.pickOpenFile
import dev.haipham22.leechtext.ui.pickSaveFile
import dev.haipham22.leechtext.ui.shareFile
import dev.haipham22.leechtext.ui.theme.AppThemePref
import dev.haipham22.leechtext.ui.theme.MonoFont
import dev.haipham22.leechtext.util.AppSettings
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.SettingsRepository
import dev.haipham22.leechtext.util.formatDateTime
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath

/**
 * Trang "Đồng bộ & sao lưu" kiểu vBook:
 * - Tài khoản đồng bộ (Google Drive OAuth 2.0 PKCE / Token)
 * - Đồng bộ thủ công (Sao lưu lên Google Drive, Khôi phục từ Google Drive, Số bản sao lưu cần giữ)
 * - Đồng bộ tự động (Đồng bộ giữa các thiết bị)
 * - Đồng bộ bằng file (.zip Xuất dữ liệu / Nhập dữ liệu)
 */
@Suppress("LongMethod")
@Composable
internal fun BackupSyncSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow

    val signedIn = settings.googleAccessToken.isNotBlank() || settings.googleRefreshToken.isNotBlank()
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var includeChapters by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var showKeepCountDialog by remember { mutableStateOf(false) }
    var driveBackupsToPick by remember { mutableStateOf<List<DriveBackupEntry>?>(null) }

    fun reloadAllAfterRestore() {
        val loaded = SettingsRepository.load()
        save(loaded)
        AppThemePref.reloadFromSettings()
    }

    if (busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
    }

    // ── 1. Tài khoản đồng bộ ──
    SyncSectionHeader("Tài khoản đồng bộ")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Phương thức đồng bộ", style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Google Drive", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Trạng thái", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (signedIn) {
                        settings.googleUserEmail.ifBlank { "Đã xác thực" }
                    } else {
                        "Chưa xác thực"
                    },
                    color = if (signedIn) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!signedIn) {
                Button(
                    onClick = { showLoginDialog = true },
                    enabled = !busy,
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Đăng nhập")
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showLoginDialog = true },
                        enabled = !busy,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text("Cấu hình") }
                    OutlinedButton(
                        onClick = {
                            save(
                                settings.copy(
                                    googleAccessToken = "",
                                    googleRefreshToken = "",
                                    googleTokenExpiry = 0L,
                                    googleUserEmail = "",
                                    syncAutoEnabled = false,
                                ),
                            )
                            statusText = "Đã đăng xuất khỏi Google Drive"
                            isError = false
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Đăng xuất", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    // ── 2. Đồng bộ thủ công ──
    SyncSectionHeader("Đồng bộ thủ công")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Sao lưu tủ sách, tiện ích, cài đặt và dữ liệu ứng dụng của bạn vào tài khoản trên (các chương đã tải xuống không được bao gồm); khôi phục chúng trên bất kỳ thiết bị nào",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sao lưu gần nhất", style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (settings.syncLastBackupTime > 0L) formatDateTime(settings.syncLastBackupTime) else "Chưa đồng bộ",
                    fontFamily = MonoFont(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                enabled = signedIn && !busy,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp),
                onClick = {
                    busy = true
                    statusText = null
                    isError = false
                    scope.launch {
                        try {
                            val log = engineLoggerFromKoin()
                            val stats = withContext(IoDispatcher) { GoogleDriveSyncService.backupToDrive(log) }
                            save(SettingsRepository.load())
                            statusText = "Đã sao lưu lên Google Drive (${stats.books} truyện, ${stats.plugins} tiện ích)"
                        } catch (e: Exception) {
                            isError = true
                            statusText = "Sao lưu lỗi: ${e.message ?: e::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sao lưu lên Google Drive")
            }

            FilledTonalButton(
                enabled = signedIn && !busy,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp),
                onClick = {
                    busy = true
                    statusText = null
                    isError = false
                    scope.launch {
                        try {
                            val log = engineLoggerFromKoin()
                            val list = withContext(IoDispatcher) { GoogleDriveSyncService.listBackups(log) }
                            if (list.isEmpty()) {
                                isError = true
                                statusText = "Chưa có bản sao lưu nào trên Google Drive"
                            } else {
                                driveBackupsToPick = list
                            }
                        } catch (e: Exception) {
                            isError = true
                            statusText = "Không lấy được danh sách sao lưu: ${e.message ?: e::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Khôi phục từ Google Drive")
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { showKeepCountDialog = true }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Số bản sao lưu cần giữ", style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        settings.syncKeepCount.toString(),
                        fontFamily = MonoFont(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    // ── 3. Đồng bộ tự động ──
    SyncSectionHeader("Đồng bộ tự động")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Đồng bộ giữa các thiết bị", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Tiến độ đọc, kệ, dấu trang và cài đặt giống nhau trên mọi máy dùng tài khoản này",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.syncAutoEnabled,
                enabled = signedIn && !busy,
                onCheckedChange = { save(settings.copy(syncAutoEnabled = it)) },
            )
        }
    }

    // ── 4. Đồng bộ bằng file (.zip) ──
    SyncSectionHeader("Đồng bộ bằng file")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Sao lưu toàn bộ dữ liệu của bạn, bao gồm các chương đã tải nếu bạn chọn, trong tệp sao lưu; khôi phục trên thiết bị bất kỳ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Bao gồm nội dung chương đã tải", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = includeChapters, onCheckedChange = { includeChapters = it }, enabled = !busy)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    enabled = !busy,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary),
                    modifier = Modifier.weight(1f).height(46.dp),
                    onClick = {
                        val runExport: (String) -> Unit = { dest ->
                            busy = true
                            statusText = null
                            isError = false
                            scope.launch {
                                try {
                                    val log = engineLoggerFromKoin()
                                    val stats =
                                        withContext(IoDispatcher) {
                                            BackupService.exportBackup(dest.toPath(), includeChapters = includeChapters, log = log)
                                        }
                                    if (IS_IOS) shareFile(dest)
                                    statusText = "Đã xuất ${stats.books} truyện, ${stats.plugins} tiện ích → $dest"
                                } catch (e: Exception) {
                                    isError = true
                                    statusText = "Xuất dữ liệu lỗi: ${e.message ?: e::class.simpleName}"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                        if (IS_IOS) {
                            runExport((EnginePaths.dataDir / "audiotext-backup.zip").toString())
                        } else {
                            pickSaveFile("Xuất dữ liệu Audiotext", "audiotext-backup.zip") { path ->
                                if (!path.isNullOrBlank()) runExport(path)
                            }
                        }
                    },
                ) {
                    Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Xuất dữ liệu")
                }

                FilledTonalButton(
                    enabled = !busy,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                    onClick = {
                        pickOpenFile("Nhập dữ liệu Audiotext", setOf("zip")) { path ->
                            if (path.isNullOrBlank()) return@pickOpenFile
                            busy = true
                            statusText = null
                            isError = false
                            scope.launch {
                                try {
                                    val log = engineLoggerFromKoin()
                                    val stats =
                                        withContext(IoDispatcher) {
                                            BackupService.importBackup(path.toPath(), log = log)
                                        }
                                    reloadAllAfterRestore()
                                    statusText = "Đã khôi phục ${stats.books} truyện, ${stats.plugins} tiện ích"
                                } catch (e: Exception) {
                                    isError = true
                                    statusText = "Nhập dữ liệu lỗi: ${e.message ?: e::class.simpleName}"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nhập dữ liệu")
                }
            }
        }
    }

    statusText?.let { msg ->
        Text(
            msg,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else primary,
            modifier = Modifier.padding(top = 10.dp, start = 4.dp),
        )
    }
    Spacer(Modifier.height(20.dp))

    // ── Dialog đăng nhập Google Drive ──
    if (showLoginDialog) {
        var clientId by remember { mutableStateOf(settings.googleClientId) }
        var clientSecret by remember { mutableStateOf(settings.googleClientSecret) }
        var manualToken by remember { mutableStateOf("") }
        var dialogErr by remember { mutableStateOf<String?>(null) }
        var signingIn by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!signingIn) showLoginDialog = false },
            title = { Text("Liên kết tài khoản Google Drive") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (IS_IOS) {
                            "Nhập Google OAuth Client ID (loại iOS) từ Google Cloud Console, hoặc dán Access Token từ Google OAuth Playground."
                        } else {
                            "Nhập Google OAuth Client ID (loại Desktop App) từ Google Cloud Console để đăng nhập tự động qua trình duyệt."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text("Google OAuth Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!IS_IOS) {
                        OutlinedTextField(
                            value = clientSecret,
                            onValueChange = { clientSecret = it },
                            label = { Text("Client Secret (tùy chọn)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Button(
                        enabled = !signingIn && clientId.isNotBlank(),
                        onClick = {
                            signingIn = true
                            dialogErr = null
                            scope.launch {
                                try {
                                    val log = engineLoggerFromKoin()
                                    val tok = startPlatformGoogleSignIn(clientId, clientSecret, log)
                                    save(
                                        settings.copy(
                                            googleClientId = clientId.trim(),
                                            googleClientSecret = clientSecret.trim(),
                                            googleAccessToken = tok.accessToken,
                                            googleRefreshToken = tok.refreshToken.ifBlank { settings.googleRefreshToken },
                                            googleTokenExpiry = tok.expiresAtMillis,
                                            googleUserEmail = tok.email,
                                        ),
                                    )
                                    statusText = "Đã liên kết Google Drive (${tok.email.ifBlank { "thành công" }})"
                                    isError = false
                                    showLoginDialog = false
                                } catch (e: Exception) {
                                    dialogErr = e.message ?: "Đăng nhập thất bại"
                                } finally {
                                    signingIn = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (signingIn) "Đang chờ xác thực trình duyệt…" else "Đăng nhập qua Google")
                    }

                    HorizontalDivider()
                    Text("Hoặc dán Google Access Token trực tiếp:", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it },
                        label = { Text("Access Token (ya29....)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        enabled = !signingIn && manualToken.isNotBlank(),
                        onClick = {
                            signingIn = true
                            dialogErr = null
                            scope.launch {
                                try {
                                    val log = engineLoggerFromKoin()
                                    val email =
                                        withContext(IoDispatcher) {
                                            GoogleDriveSyncService.verifyAccessToken(manualToken, log)
                                        }
                                    save(
                                        settings.copy(
                                            googleClientId = clientId.trim(),
                                            googleClientSecret = clientSecret.trim(),
                                            googleAccessToken = manualToken.trim(),
                                            googleTokenExpiry = 0L,
                                            googleUserEmail = email,
                                        ),
                                    )
                                    statusText = "Đã kết nối Google Drive ($email)"
                                    isError = false
                                    showLoginDialog = false
                                } catch (e: Exception) {
                                    dialogErr = e.message ?: "Token không hợp lệ"
                                } finally {
                                    signingIn = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Xác nhận Token") }

                    dialogErr?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !signingIn, onClick = { showLoginDialog = false }) { Text("Đóng") }
            },
        )
    }

    // ── Dialog chọn số bản sao lưu cần giữ ──
    if (showKeepCountDialog) {
        AlertDialog(
            onDismissRequest = { showKeepCountDialog = false },
            title = { Text("Số bản sao lưu cần giữ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 3, 5, 10, 20).forEach { count ->
                        val sel = settings.syncKeepCount == count
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable {
                                    save(settings.copy(syncKeepCount = count))
                                    showKeepCountDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("$count bản sao lưu", fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                            if (sel) Icon(Icons.Filled.Check, contentDescription = null, tint = primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showKeepCountDialog = false }) { Text("Đóng") } },
        )
    }

    // ── Dialog chọn bản sao lưu trên Google Drive để khôi phục ──
    driveBackupsToPick?.let { list ->
        AlertDialog(
            onDismissRequest = { driveBackupsToPick = null },
            title = { Text("Chọn bản sao lưu để khôi phục") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.take(10).forEach { entry ->
                        val sizeKb = (entry.sizeBytes / 1024L).coerceAtLeast(1L)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    driveBackupsToPick = null
                                    busy = true
                                    statusText = null
                                    isError = false
                                    scope.launch {
                                        try {
                                            val log = engineLoggerFromKoin()
                                            val stats =
                                                withContext(IoDispatcher) {
                                                    GoogleDriveSyncService.restoreFromDrive(entry.id, log)
                                                }
                                            reloadAllAfterRestore()
                                            statusText = "Đã khôi phục từ Google Drive (${stats.books} truyện, ${stats.plugins} tiện ích)"
                                        } catch (e: Exception) {
                                            isError = true
                                            statusText = "Khôi phục lỗi: ${e.message ?: e::class.simpleName}"
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${entry.createdTime.take(19).replace('T', ' ')} · ${sizeKb} KB",
                                    fontFamily = MonoFont(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { driveBackupsToPick = null }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun SyncSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp),
    )
}
