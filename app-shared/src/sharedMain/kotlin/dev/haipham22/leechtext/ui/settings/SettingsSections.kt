package dev.haipham22.leechtext.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.resources.Res
import dev.haipham22.leechtext.resources.backup_caption
import dev.haipham22.leechtext.resources.backup_export
import dev.haipham22.leechtext.resources.backup_export_done
import dev.haipham22.leechtext.resources.backup_failed
import dev.haipham22.leechtext.resources.backup_import
import dev.haipham22.leechtext.resources.backup_import_done
import dev.haipham22.leechtext.resources.backup_include_chapters
import dev.haipham22.leechtext.resources.backup_title
import dev.haipham22.leechtext.resources.conn_delay_caption
import dev.haipham22.leechtext.resources.conn_delay_title
import dev.haipham22.leechtext.resources.conn_max_caption
import dev.haipham22.leechtext.resources.conn_max_title
import dev.haipham22.leechtext.resources.conn_note
import dev.haipham22.leechtext.resources.conn_retry_caption
import dev.haipham22.leechtext.resources.conn_retry_title
import dev.haipham22.leechtext.resources.conn_timeout_caption
import dev.haipham22.leechtext.resources.conn_timeout_title
import dev.haipham22.leechtext.resources.conn_ua_caption
import dev.haipham22.leechtext.resources.conn_ua_title
import dev.haipham22.leechtext.resources.lang_name_en
import dev.haipham22.leechtext.resources.lang_name_vi
import dev.haipham22.leechtext.resources.privacy_crash_caption
import dev.haipham22.leechtext.resources.privacy_crash_title
import dev.haipham22.leechtext.resources.privacy_debuglog_caption
import dev.haipham22.leechtext.resources.privacy_debuglog_title
import dev.haipham22.leechtext.resources.reader_add_font
import dev.haipham22.leechtext.resources.reader_font
import dev.haipham22.leechtext.resources.reader_font_caption
import dev.haipham22.leechtext.resources.settings_language_field
import dev.haipham22.leechtext.resources.settings_language_restart
import dev.haipham22.leechtext.resources.settings_theme_title
import dev.haipham22.leechtext.resources.storage_pick
import dev.haipham22.leechtext.resources.storage_pick_dialog_title
import dev.haipham22.leechtext.resources.storage_workdir_caption
import dev.haipham22.leechtext.resources.storage_workdir_title
import dev.haipham22.leechtext.resources.summary_connection
import dev.haipham22.leechtext.resources.summary_off
import dev.haipham22.leechtext.resources.summary_on
import dev.haipham22.leechtext.resources.summary_syntax_on
import dev.haipham22.leechtext.resources.summary_tools_configured
import dev.haipham22.leechtext.resources.summary_trash_rules
import dev.haipham22.leechtext.resources.syntax_css_desc
import dev.haipham22.leechtext.resources.syntax_dropcaps_desc
import dev.haipham22.leechtext.resources.syntax_html_desc
import dev.haipham22.leechtext.resources.syntax_txt_desc
import dev.haipham22.leechtext.resources.theme_dark
import dev.haipham22.leechtext.resources.theme_light
import dev.haipham22.leechtext.resources.theme_system
import dev.haipham22.leechtext.ui.IS_IOS
import dev.haipham22.leechtext.ui.pickDirectory
import dev.haipham22.leechtext.ui.reader.nextReaderFont
import dev.haipham22.leechtext.ui.reader.readerFontLabel
import dev.haipham22.leechtext.ui.theme.AppThemePref
import dev.haipham22.leechtext.ui.theme.MonoFont
import dev.haipham22.leechtext.util.AppSettings
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** 6 trang con của Cài đặt — mỗi mục trong hub mở 1 trang chỉnh riêng. */

/** Trang chọn ngôn ngữ UI — dropdown; N5 đổi ngôn ngữ áp dụng ngay không cần restart. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("MultipleEmitters") // helper emit nhiều node có chủ đích — caller đặt trong scope Column/Row
internal fun LanguageSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    // Giao diện app: system/light/dark — áp ngay qua AppThemePref, persist setting.json
    ThemeSettingRow()
    val toggleOrientation = dev.haipham22.leechtext.ui.reader.LocalWindowOrientationToggle.current
    if (toggleOrientation != null) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Bố cục cửa sổ (Dọc / Ngang)", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Chuyển nhanh giữa khung dọc kiểu điện thoại (430×840) và khung ngang (1280×800)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = toggleOrientation) {
                Text("Đổi Dọc / Ngang")
            }
        }
    }
    // Tên ngôn ngữ giữ nguyên dạng endonym (không dịch theo locale đang chọn)
    val options = listOf("vi" to stringResource(Res.string.lang_name_vi), "en" to stringResource(Res.string.lang_name_en))
    val current = options.firstOrNull { it.first == settings.language } ?: options.first()
    var expanded by remember { mutableStateOf(false) }

    // Dropdown full-width dưới label — không trôi lơ lửng bên phải, không trùng
    // tên màn (dogfood 260905)
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = current.second,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(Res.string.settings_language_field)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true),
            textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont()),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (code, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        save(settings.copy(language = code))
                    },
                )
            }
        }
    }
    // iOS: locale override không recompose stringResource (appLanguageProviders rỗng —
    // không có reflection trên Native) → hint restart thay vì lặng lẽ không ăn (dogfood 260902).
    if (IS_IOS) {
        Text(
            stringResource(Res.string.settings_language_restart),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

/** Chọn theme app: mặc định (theo hệ thống) / sáng / tối — FilterChips, áp ngay khi bấm. */
@Composable
private fun ThemeSettingRow() {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(stringResource(Res.string.settings_theme_title), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            listOf(
                "system" to Res.string.theme_system,
                "light" to Res.string.theme_light,
                "dark" to Res.string.theme_dark,
            ).forEach { (key, labelRes) ->
                val selected = AppThemePref.value == key
                androidx.compose.material3.FilterChip(
                    selected = selected,
                    onClick = { AppThemePref.set(key) },
                    // Chip selected: check + label teal — fill tối lẫn nền phải phân biệt được
                    // (dogfood 260905)
                    leadingIcon =
                    if (selected) {
                        {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    label = {
                        Text(
                            stringResource(labelRes),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun ConnectionSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    NumberSettingRow(
        stringResource(Res.string.conn_max_title),
        stringResource(Res.string.conn_max_caption),
        settings.maxConn,
    ) { save(settings.copy(maxConn = it)) }
    NumberSettingRow(
        stringResource(Res.string.conn_retry_title),
        stringResource(Res.string.conn_retry_caption),
        settings.reConn,
    ) { save(settings.copy(reConn = it)) }
    NumberSettingRow(
        stringResource(Res.string.conn_timeout_title),
        // Hiển thị giây ("90 giây") thay vì ms thô "90000 ms" — ô nhập vẫn là ms
        stringResource(Res.string.conn_timeout_caption, settings.timeout / 1000),
        settings.timeout,
    ) { save(settings.copy(timeout = it)) }
    NumberSettingRow(
        stringResource(Res.string.conn_delay_title),
        stringResource(Res.string.conn_delay_caption),
        settings.delay,
    ) { save(settings.copy(delay = it)) }
    SettingFieldRow(
        stringResource(Res.string.conn_ua_title),
        stringResource(Res.string.conn_ua_caption),
        settings.userAgent,
    ) { save(settings.copy(userAgent = it)) }
    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text("Cập nhật tự động (GitHub)", style = MaterialTheme.typography.titleSmall)
    SettingFieldRow(
        "GitHub Repository",
        "Định dạng owner/repo (mặc định Pie369/audiotext)",
        settings.githubRepo,
    ) { save(settings.copy(githubRepo = it.trim())) }
    SettingFieldRow(
        "GitHub Token (cho repo private)",
        "Personal Access Token có quyền đọc Releases (bỏ trống nếu repo public)",
        settings.githubToken,
    ) { save(settings.copy(githubToken = it.trim())) }
    Text(
        stringResource(Res.string.conn_note),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
internal fun StorageSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.storage_workdir_title), style = MaterialTheme.typography.bodyMedium)
            Text(
                settings.workPath.ifEmpty { "~/.leechtext" },
                fontFamily = MonoFont(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(Res.string.storage_workdir_caption),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val pickDialogTitle = stringResource(Res.string.storage_pick_dialog_title)
        OutlinedButton(onClick = {
            pickDirectory(pickDialogTitle) { dir -> if (dir != null) save(settings.copy(workPath = dir)) }
        }) { Text(stringResource(Res.string.storage_pick)) }
    }

    // ── Sao lưu & Khôi phục (.zip) — đồng bộ Windows <-> iOS ──
    BackupRestoreCard(onRestored = {
        save(dev.haipham22.leechtext.util.SettingsRepository.load())
    })
}

@Composable
private fun BackupRestoreCard(onRestored: () -> Unit) {
    var includeChapters by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val exportTitle = stringResource(dev.haipham22.leechtext.resources.Res.string.backup_export)
    val importTitle = stringResource(dev.haipham22.leechtext.resources.Res.string.backup_import)
    val exportDoneTpl = stringResource(dev.haipham22.leechtext.resources.Res.string.backup_export_done, "%1\$d", "%2\$d", "%3\$s")
    val importDoneTpl = stringResource(dev.haipham22.leechtext.resources.Res.string.backup_import_done, "%1\$d", "%2\$d")
    val failedTpl = stringResource(dev.haipham22.leechtext.resources.Res.string.backup_failed, "%1\$s")

    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        androidx.compose.material3.HorizontalDivider()
        Text(
            stringResource(dev.haipham22.leechtext.resources.Res.string.backup_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(dev.haipham22.leechtext.resources.Res.string.backup_caption),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(dev.haipham22.leechtext.resources.Res.string.backup_include_chapters),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = includeChapters, onCheckedChange = { includeChapters = it }, enabled = !busy)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    val runExport: (String) -> Unit = { dest ->
                        busy = true
                        statusText = null
                        isError = false
                        scope.launch {
                            try {
                                val log = dev.haipham22.leechtext.di.engineLoggerFromKoin()
                                val stats =
                                    kotlinx.coroutines.withContext(dev.haipham22.leechtext.ui.IoDispatcher) {
                                        dev.haipham22.leechtext.action.BackupService.exportBackup(
                                            okio.Path.Companion.run { dest.toPath() },
                                            includeChapters = includeChapters,
                                            log = log,
                                        )
                                    }
                                if (IS_IOS) dev.haipham22.leechtext.ui.shareFile(dest)
                                statusText =
                                    exportDoneTpl
                                        .replace("%1\$d", stats.books.toString())
                                        .replace("%2\$d", stats.plugins.toString())
                                        .replace("%3\$s", dest)
                            } catch (e: Exception) {
                                isError = true
                                statusText = failedTpl.replace("%1\$s", e.message ?: e::class.simpleName.orEmpty())
                            } finally {
                                busy = false
                            }
                        }
                    }
                    if (IS_IOS) {
                        val iosOut = (dev.haipham22.leechtext.util.EnginePaths.dataDir / "leechtext-backup.zip").toString()
                        runExport(iosOut)
                    } else {
                        dev.haipham22.leechtext.ui.pickSaveFile(exportTitle, "leechtext-backup.zip") { path ->
                            if (!path.isNullOrBlank()) runExport(path)
                        }
                    }
                },
            ) { Text(exportTitle) }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    dev.haipham22.leechtext.ui.pickOpenFile(importTitle, setOf("zip")) { path ->
                        if (path.isNullOrBlank()) return@pickOpenFile
                        busy = true
                        statusText = null
                        isError = false
                        scope.launch {
                            try {
                                val log = dev.haipham22.leechtext.di.engineLoggerFromKoin()
                                val stats =
                                    kotlinx.coroutines.withContext(dev.haipham22.leechtext.ui.IoDispatcher) {
                                        dev.haipham22.leechtext.action.BackupService.importBackup(
                                            okio.Path.Companion.run { path.toPath() },
                                            log = log,
                                        )
                                    }
                                onRestored()
                                statusText =
                                    importDoneTpl
                                        .replace("%1\$d", stats.books.toString())
                                        .replace("%2\$d", stats.plugins.toString())
                            } catch (e: Exception) {
                                isError = true
                                statusText = failedTpl.replace("%1\$s", e.message ?: e::class.simpleName.orEmpty())
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            ) { Text(importTitle) }
        }
        statusText?.let { msg ->
            Text(
                msg,
                style = MaterialTheme.typography.labelSmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Trang Đọc truyện — chọn font đọc từ danh sách đầy đủ (gồm font người dùng thêm) & cấu hình AI TTS. */
@Composable
internal fun ReaderSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    var showFontPicker by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.reader_font), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(Res.string.reader_font_caption),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedButton(onClick = { showFontPicker = true }) {
                Text(
                    readerFontLabel(settings.readerFont),
                    fontFamily = dev.haipham22.leechtext.ui.reader.readerFontFamily(settings.readerFont),
                )
            }
            TextButton(onClick = { dev.haipham22.leechtext.ui.reader.openFontsFolder() }) {
                Text(stringResource(Res.string.reader_add_font))
            }
        }
    }
    if (showFontPicker) {
        dev.haipham22.leechtext.ui.reader.ReaderFontPicker(
            font = settings.readerFont,
            onPick = { key ->
                save(settings.copy(readerFont = key))
                showFontPicker = false
            },
            onDismiss = { showFontPicker = false },
        )
    }

    // ── Giọng đọc AI (TTS): ChillAudio (4 giọng Việt), Google TTS, OpenAI / Custom AI TTS ──
    AiTtsSettingsCard(settings, save)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiTtsSettingsCard(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    var voices by remember { mutableStateOf<List<dev.haipham22.leechtext.ui.reader.TtsVoice>>(emptyList()) }
    var expanded by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testErr by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        voices =
            kotlinx.coroutines.withContext(dev.haipham22.leechtext.ui.IoDispatcher) {
                dev.haipham22.leechtext.ui.reader.PlatformTts
                    .listVoices()
            }
    }

    val currentVoiceName =
        voices.firstOrNull { it.id == settings.ttsVoice }?.name
            ?: settings.ttsVoice

    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        androidx.compose.material3.HorizontalDivider()
        Text("Giọng đọc AI (TTS)", style = MaterialTheme.typography.titleSmall)
        Text(
            "Hỗ trợ ChillAudio TTS (4 giọng Việt AI miễn phí), Google TTS, OpenAI / Custom AI TTS và giọng hệ thống.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = currentVoiceName,
                onValueChange = {},
                readOnly = true,
                label = { Text("Giọng đọc mặc định") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true),
                textStyle = MaterialTheme.typography.labelMedium,
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                voices.forEach { v ->
                    DropdownMenuItem(
                        text = { Text("${v.name} (${v.lang})") },
                        onClick = {
                            expanded = false
                            save(settings.copy(ttsVoice = v.id))
                        },
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = !testing,
                onClick = {
                    testing = true
                    testErr = null
                    dev.haipham22.leechtext.ui.reader.PlatformTts.speak(
                        text = "Xin chào! Đây là giọng đọc truyện AI tiếng Việt của ứng dụng LeechText.",
                        rate = settings.ttsRate,
                        voiceId = settings.ttsVoice,
                        onDone = { scope.launch { testing = false } },
                        onError = { err ->
                            scope.launch {
                                testErr = err
                                testing = false
                            }
                        },
                    )
                },
            ) { Text(if (testing) "Đang đọc thử…" else "Nghe thử giọng") }

            if (testing) {
                TextButton(onClick = {
                    dev.haipham22.leechtext.ui.reader.PlatformTts.stop()
                    testing = false
                }) { Text("Dừng") }
            }
        }

        testErr?.let { err ->
            Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }

        SettingFieldRow(
            "AI TTS API URL (OpenAI / Custom)",
            "Dùng cho giọng OpenAI hoặc nền tảng tương thích (/v1/audio/speech)",
            settings.ttsApiUrl,
        ) { save(settings.copy(ttsApiUrl = it.trim())) }

        SettingFieldRow(
            "AI TTS API Key",
            "Bỏ trống nếu dùng ChillAudio hoặc Google TTS miễn phí",
            settings.ttsApiKey,
        ) { save(settings.copy(ttsApiKey = it.trim())) }
    }
}

@Composable
internal fun SyntaxSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    StyleSyntaxItem(
        label = "DropCaps",
        description = stringResource(Res.string.syntax_dropcaps_desc),
        checked = settings.dropcapsEnabled,
        syntax = settings.dropSyntax,
        onCheckedChange = { save(settings.copy(dropcapsEnabled = it)) },
        onSyntaxChange = { save(settings.copy(dropSyntax = it)) },
    )
    StyleSyntaxItem(
        label = "HTML SYNTAX",
        description = stringResource(Res.string.syntax_html_desc),
        checked = settings.htmlChecked,
        syntax = settings.htmlSyntax,
        onCheckedChange = { save(settings.copy(htmlChecked = it)) },
        onSyntaxChange = { save(settings.copy(htmlSyntax = it)) },
    )
    StyleSyntaxItem(
        label = "TXT SYNTAX",
        description = stringResource(Res.string.syntax_txt_desc),
        checked = settings.txtChecked,
        syntax = settings.txtSyntax,
        onCheckedChange = { save(settings.copy(txtChecked = it)) },
        onSyntaxChange = { save(settings.copy(txtSyntax = it)) },
    )
    StyleSyntaxItem(
        label = "CSS SYNTAX",
        description = stringResource(Res.string.syntax_css_desc),
        checked = settings.cssChecked,
        syntax = settings.cssSyntax,
        onCheckedChange = { save(settings.copy(cssChecked = it)) },
        onSyntaxChange = { save(settings.copy(cssSyntax = it)) },
    )
}

@Composable
internal fun ToolsSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    ToolsSettingCard(
        calibre = settings.calibre,
        kindlegen = settings.kindlegen,
        onCalibreChange = { save(settings.copy(calibre = it)) },
        onKindlegenChange = { save(settings.copy(kindlegen = it)) },
    )
}

@Composable
internal fun TrashSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    val globalTts = dev.haipham22.leechtext.ui.reader.LocalGlobalTts.current
    TrashSettingCard(
        trash = settings.trash,
        onChange = { updated ->
            save(settings.copy(trash = updated))
            globalTts?.updateTrashRules(updated)
        },
    )
}

@Composable
@Suppress("MultipleEmitters") // helper emit nhiều node có chủ đích — caller đặt trong scope Column/Row
internal fun PrivacySection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
    onCrashReportChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.privacy_crash_title), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(Res.string.privacy_crash_caption),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = settings.crashReportEnabled,
            onCheckedChange = { enabled ->
                save(settings.copy(crashReportEnabled = enabled))
                onCrashReportChange(enabled)
            },
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.privacy_debuglog_title), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(Res.string.privacy_debuglog_caption),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = settings.debugLog,
            onCheckedChange = { enabled ->
                save(settings.copy(debugLog = enabled))
                dev.haipham22.leechtext.EngineConfig
                    .reload()
            },
        )
    }
}

/** Summary hiển thị trên hub — giá trị hiện tại của nhóm, mono. */
@Composable
internal fun summaryFor(
    s: SettingsSection,
    settings: AppSettings,
): String = when (s) {
    SettingsSection.PERSONALIZATION -> {
        val styleLabel =
            when (AppThemePref.uiStyle) {
                "liquid_glass" -> "Liquid Glass"
                "flat" -> "Phẳng"
                "eink" -> "E-Ink"
                else -> "Material 3"
            }
        "$styleLabel · ${AppThemePref.accentColorHex.uppercase()}"
    }

    SettingsSection.BACKUP_SYNC -> {
        if (settings.googleAccessToken.isNotBlank() || settings.googleRefreshToken.isNotBlank()) {
            settings.googleUserEmail.ifBlank { "Google Drive · Đã liên kết" }
        } else {
            "Google Drive · Chưa xác thực"
        }
    }

    SettingsSection.CONNECTION -> stringResource(Res.string.summary_connection, settings.maxConn, settings.timeout / 1000)

    SettingsSection.STORAGE -> settings.workPath.ifEmpty { "~/.leechtext" }

    SettingsSection.READER -> readerFontLabel(settings.readerFont)

    SettingsSection.SYNTAX ->
        stringResource(
            Res.string.summary_syntax_on,
            listOf(
                settings.dropcapsEnabled,
                settings.htmlChecked,
                settings.txtChecked,
                settings.cssChecked,
            ).count { it },
        )

    SettingsSection.TOOLS -> stringResource(Res.string.summary_tools_configured, listOf(settings.calibre, settings.kindlegen).count { it.isNotBlank() })

    SettingsSection.TRASH -> stringResource(Res.string.summary_trash_rules, settings.trash.size)

    SettingsSection.PRIVACY -> stringResource(if (settings.crashReportEnabled) Res.string.summary_on else Res.string.summary_off)

    SettingsSection.LANGUAGE -> stringResource(if (settings.language == "en") Res.string.lang_name_en else Res.string.lang_name_vi)
}
