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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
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
import dev.haipham22.leechtext.AppInfo
import dev.haipham22.leechtext.action.BackupService
import dev.haipham22.leechtext.action.DriveBackupEntry
import dev.haipham22.leechtext.action.GoogleDriveSyncService
import dev.haipham22.leechtext.di.engineLoggerFromKoin
import dev.haipham22.leechtext.ui.IS_IOS
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.openUrl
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
    val savedClientIdForPlatform =
        settings.googleClientId.takeIf { saved ->
            saved.isNotBlank() &&
                !(IS_IOS && saved == AppInfo.GOOGLE_CLIENT_ID_DESKTOP) &&
                !(!IS_IOS && saved == AppInfo.GOOGLE_CLIENT_ID_IOS)
        }.orEmpty()
    val effectiveClientId =
        savedClientIdForPlatform.ifBlank {
            if (IS_IOS) AppInfo.GOOGLE_CLIENT_ID_IOS else AppInfo.GOOGLE_CLIENT_ID_DESKTOP
        }
    val effectiveClientSecret =
        if (IS_IOS) {
            ""
        } else {
            settings.googleClientSecret.ifBlank { AppInfo.GOOGLE_CLIENT_SECRET_DESKTOP }
        }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var includeChapters by remember { mutableStateOf(false) }
    var showSetupDialog by remember { mutableStateOf(false) }
    var showKeepCountDialog by remember { mutableStateOf(false) }
    var driveBackupsToPick by remember { mutableStateOf<List<DriveBackupEntry>?>(null) }

    fun launchGoogleSignIn(
        clientId: String,
        clientSecret: String,
    ) {
        busy = true
        statusText = "Đang mở trang chọn tài khoản Google…"
        isError = false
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
                statusText = "Đã đăng nhập Google Drive (${tok.email.ifBlank { "thành công" }})"
                isError = false
            } catch (e: Exception) {
                isError = true
                statusText = e.message ?: "Đăng nhập Google thất bại"
            } finally {
                busy = false
            }
        }
    }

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
                    onClick = {
                        // iOS không cần Client Secret -> 1 chạm mở thẳng "Chọn tài khoản Google"!
                        // Windows Desktop app theo quy định Google bắt buộc kèm Client Secret (GOCSPX-...).
                        val ready = effectiveClientId.isNotBlank() && (IS_IOS || effectiveClientSecret.isNotBlank())
                        if (ready) {
                            launchGoogleSignIn(effectiveClientId, effectiveClientSecret)
                        } else {
                            showSetupDialog = true
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy) "Đang chờ chọn tài khoản Google…" else "Tiếp tục với Google")
                }
                if ((settings.googleClientId.isNotBlank() || settings.googleClientSecret.isNotBlank()) && !busy) {
                    TextButton(
                        onClick = { showSetupDialog = true },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("Sửa cấu hình Google OAuth", style = MaterialTheme.typography.labelSmall) }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val ready = effectiveClientId.isNotBlank() && (IS_IOS || effectiveClientSecret.isNotBlank())
                            if (ready) {
                                launchGoogleSignIn(effectiveClientId, effectiveClientSecret)
                            } else {
                                showSetupDialog = true
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text("Đổi tài khoản") }
                    OutlinedButton(
                        onClick = {
                            save(
                                settings.copy(
                                    googleClientId = "",
                                    googleClientSecret = "",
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
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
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
                            save(SettingsRepository.load())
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

    // ── Thiết lập nhanh 1 lần duy nhất (Windows cần kèm Client Secret GOCSPX-... của Desktop app) ──
    if (showSetupDialog) {
        var clientId by remember { mutableStateOf(effectiveClientId) }
        var clientSecret by remember { mutableStateOf(effectiveClientSecret) }

        AlertDialog(
            onDismissRequest = { showSetupDialog = false },
            title = { Text("Bật đăng nhập Google 1 chạm") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (IS_IOS) {
                            "Nhập Google OAuth Client ID (iOS) 1 lần duy nhất; từ lần sau bấm \"Tiếp tục với Google\" sẽ mở thẳng trang Chọn tài khoản."
                        } else {
                            "Client ID Desktop đã được điền sẵn. Theo quy định của Google với ứng dụng Desktop, hãy dán thêm mã Client Secret (bắt đầu bằng GOCSPX-...) 1 lần duy nhất:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { openUrl("https://console.cloud.google.com/auth/clients") },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Mở Google Cloud → Clients để copy Client Secret")
                    }
                    OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text("Google OAuth Client ID") },
                        placeholder = { Text("xxxx.apps.googleusercontent.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!IS_IOS) {
                        OutlinedTextField(
                            value = clientSecret,
                            onValueChange = { clientSecret = it },
                            label = { Text("Client Secret (bắt buộc cho Windows)") },
                            placeholder = { Text("GOCSPX-...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = clientId.isNotBlank() && (IS_IOS || clientSecret.isNotBlank()),
                    onClick = {
                        showSetupDialog = false
                        launchGoogleSignIn(clientId.trim(), clientSecret.trim())
                    },
                ) { Text("Tiếp tục với Google") }
            },
            dismissButton = {
                TextButton(onClick = { showSetupDialog = false }) { Text("Hủy") }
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
