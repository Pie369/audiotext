package dev.haipham22.leechtext.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.haipham22.leechtext.ui.reader.ReaderFontKeys
import dev.haipham22.leechtext.ui.reader.UserFonts
import dev.haipham22.leechtext.ui.reader.openFontsFolder
import dev.haipham22.leechtext.ui.reader.readerFontFamily
import dev.haipham22.leechtext.ui.reader.readerFontLabel
import dev.haipham22.leechtext.ui.theme.AppThemePref
import dev.haipham22.leechtext.ui.theme.MonoFont
import dev.haipham22.leechtext.ui.theme.UiFontOptions
import dev.haipham22.leechtext.ui.theme.parseHexColorOrDefault
import dev.haipham22.leechtext.ui.theme.uiFontFamily
import dev.haipham22.leechtext.ui.theme.uiFontLabel
import dev.haipham22.leechtext.util.AppSettings
import kotlin.math.roundToInt

private val AccentPresets =
    listOf(
        "#0288D1",
        "#006A63",
        "#1E88E5",
        "#7C4DFF",
        "#E91E63",
        "#F4511E",
        "#FB8C00",
        "#43A047",
        "#00897B",
        "#3949AB",
        "#6D4C41",
        "#455A64",
    )

/**
 * Trang "Cá nhân hoá" kiểu vBook:
 * - Kiểu giao diện (4 bản xem trước: Material 3, Liquid Glass, Phẳng, E-Ink)
 * - Giao diện (Màu sắc, Chủ đề 4 chế độ, Liquid Glass, Nền)
 * - Màn hình (AMOLED đen tuyệt đối)
 * - Lái xe (Chế độ lái xe nút lớn + Giảm độ sáng sau 30 giây)
 * - Văn bản (Phông chữ và kích thước)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonalizationSection(
    settings: AppSettings,
    save: (AppSettings) -> Unit,
) {
    var showColorDialog by remember { mutableStateOf(false) }
    var showLiquidDialog by remember { mutableStateOf(false) }
    var showBgDialog by remember { mutableStateOf(false) }
    var showUiFontDialog by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }

    val primary = MaterialTheme.colorScheme.primary
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow

    // ── 1. Kiểu giao diện ──
    SectionLabel("Kiểu giao diện")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UiStylePreviewCard(
                    key = "material3",
                    label = "Material 3",
                    selected = AppThemePref.uiStyle == "material3",
                    accent = primary,
                    modifier = Modifier.weight(1f),
                    onClick = { AppThemePref.updateUiStyle("material3") },
                )
                UiStylePreviewCard(
                    key = "liquid_glass",
                    label = "Liquid Glass",
                    selected = AppThemePref.uiStyle == "liquid_glass",
                    accent = primary,
                    modifier = Modifier.weight(1f),
                    onClick = { AppThemePref.updateUiStyle("liquid_glass") },
                )
                UiStylePreviewCard(
                    key = "flat",
                    label = "Phẳng",
                    selected = AppThemePref.uiStyle == "flat",
                    accent = primary,
                    modifier = Modifier.weight(1f),
                    onClick = { AppThemePref.updateUiStyle("flat") },
                )
                UiStylePreviewCard(
                    key = "eink",
                    label = "E-Ink",
                    selected = AppThemePref.uiStyle == "eink",
                    accent = primary,
                    modifier = Modifier.weight(1f),
                    onClick = { AppThemePref.updateUiStyle("eink") },
                )
            }
            val desc =
                when (AppThemePref.uiStyle) {
                    "liquid_glass" -> "Kính mờ phản xạ trang phía sau"
                    "flat" -> "Bề mặt phẳng tối giản, rõ ràng, nhẹ mắt"
                    "eink" -> "Tương phản trắng đen cao tối ưu cho màn hình E-Ink"
                    else -> "Giao diện Material 3 hài hòa theo tông màu nhấn"
                }
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // ── 2. Giao diện ──
    SectionLabel("Giao diện")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            // Màu sắc
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { showColorDialog = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Màu sắc", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        AppThemePref.accentColorHex.uppercase(),
                        fontFamily = MonoFont(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(AppThemePref.accentColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = "Chọn màu",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            // Chủ đề: 4 nút segmented (Hệ thống / Sáng / Tối / Tự động theo giờ)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Chủ đề", style = MaterialTheme.typography.bodyLarge)
                    val modeLabel =
                        when (AppThemePref.value) {
                            "light" -> "Sáng"
                            "dark" -> "Tối"
                            "auto_time" -> "Tự động theo giờ (19h–6h)"
                            else -> "Theo hệ thống"
                        }
                    Text(
                        modeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(
                            "system" to Icons.Filled.Contrast,
                            "light" to Icons.Filled.WbSunny,
                            "dark" to Icons.Filled.DarkMode,
                            "auto_time" to Icons.Filled.Schedule,
                        ).forEach { (key, icon) ->
                            val sel = AppThemePref.value == key
                            IconButton(
                                onClick = { AppThemePref.set(key) },
                                modifier =
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) primary.copy(alpha = 0.22f) else Color.Transparent),
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = key,
                                    tint = if (sel) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            // Liquid Glass mode
            PersonalizationNavRow(
                title = "Liquid Glass",
                subtitle =
                if (AppThemePref.liquidGlassMode == "tinted") {
                    "Kính phủ màu theo tông nhấn"
                } else {
                    "Chọn kính trong suốt hoặc phủ màu (Đang chọn: Trong suốt)"
                },
                onClick = { showLiquidDialog = true },
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            // Nền
            PersonalizationNavRow(
                title = "Nền",
                subtitle =
                when (AppThemePref.appBackground) {
                    "soft" -> "Xám xanh dịu mắt"
                    "warm" -> "Giấy ấm cổ điển"
                    else -> "Không nền"
                },
                onClick = { showBgDialog = true },
            )
        }
    }

    // ── 3. Màn hình ──
    SectionLabel("Màn hình")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            PersonalizationSwitchRow(
                title = "Chế độ màu AMOLED",
                subtitle = "Nền ứng dụng chuyển sang đen tuyệt đối khi bật chế độ ban đêm",
                checked = AppThemePref.amoledDark,
                onCheckedChange = { AppThemePref.updateAmoledDark(it) },
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            PersonalizationSwitchRow(
                title = "Giữ sáng màn hình khi vừa đọc vừa nghe",
                subtitle = "Không tự tắt màn hình khi mở trang đọc truyện kèm highlight audio; chỉ nghe không đọc vẫn tắt theo hệ thống",
                checked = AppThemePref.keepScreenOnReadingAudio,
                onCheckedChange = { AppThemePref.updateKeepScreenOnReadingAudio(it) },
            )
        }
    }

    // ── 4. Lái xe ──
    SectionLabel("Lái xe")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            PersonalizationSwitchRow(
                title = "Chế độ lái xe",
                subtitle = "Các nút lớn để nghe sách khi lái xe, kèm nút đóng",
                checked = AppThemePref.drivingMode,
                onCheckedChange = { AppThemePref.updateDrivingMode(it) },
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            PersonalizationSwitchRow(
                title = "Giảm độ sáng",
                subtitle = "Giảm độ sáng sau 30 giây không chạm; chạm để sáng lại",
                checked = AppThemePref.drivingDimScreen,
                onCheckedChange = { AppThemePref.updateDrivingDimScreen(it) },
            )
        }
    }

    // ── 5. Văn bản ──
    SectionLabel("Văn bản")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            PersonalizationNavRow(
                title = "Phông chữ & cỡ chữ giao diện",
                subtitle = "${uiFontLabel(AppThemePref.uiFont)} · ${(AppThemePref.uiFontScale * 100).roundToInt()}%",
                onClick = { showUiFontDialog = true },
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            PersonalizationNavRow(
                title = "Phông chữ & cỡ chữ đọc truyện",
                subtitle = "${readerFontLabel(settings.readerFont)} · ${settings.readerFontSize}sp",
                onClick = { showFontDialog = true },
            )
        }
    }

    Spacer(Modifier.height(16.dp))

    // ── Dialog chọn màu sắc ──
    if (showColorDialog) {
        var hexInput by remember { mutableStateOf(AppThemePref.accentColorHex) }
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            title = { Text("Chọn màu nhấn") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AccentPresets.forEach { preset ->
                            val c = parseHexColorOrDefault(preset)
                            val sel = hexInput.equals(preset, ignoreCase = true)
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (sel) 3.dp else 1.dp,
                                        color = if (sel) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape,
                                    )
                                    .clickable {
                                        hexInput = preset
                                        AppThemePref.updateAccentColor(preset)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (sel) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { hexInput = it.trim() },
                        label = { Text("Mã màu Hex (vd: #0288D1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val normalized = if (hexInput.startsWith("#")) hexInput else "#$hexInput"
                    AppThemePref.updateAccentColor(normalized)
                    showColorDialog = false
                }) { Text("Áp dụng") }
            },
            dismissButton = { TextButton(onClick = { showColorDialog = false }) { Text("Đóng") } },
        )
    }

    // ── Dialog Liquid Glass ──
    if (showLiquidDialog) {
        AlertDialog(
            onDismissRequest = { showLiquidDialog = false },
            title = { Text("Hiệu ứng Liquid Glass") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "translucent" to "Kính trong suốt nhẹ",
                        "tinted" to "Kính phủ màu theo màu nhấn",
                    ).forEach { (key, label) ->
                        val sel = AppThemePref.liquidGlassMode == key
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable {
                                    AppThemePref.updateLiquidGlassMode(key)
                                    AppThemePref.updateUiStyle("liquid_glass")
                                    showLiquidDialog = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                            if (sel) Icon(Icons.Filled.Check, contentDescription = null, tint = primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLiquidDialog = false }) { Text("Đóng") } },
        )
    }

    // ── Dialog Nền ứng dụng ──
    if (showBgDialog) {
        AlertDialog(
            onDismissRequest = { showBgDialog = false },
            title = { Text("Nền ứng dụng") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "none" to "Không nền (Mặc định)",
                        "soft" to "Xám xanh dịu mắt",
                        "warm" to "Giấy ấm cổ điển",
                    ).forEach { (key, label) ->
                        val sel = AppThemePref.appBackground == key
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable {
                                    AppThemePref.updateAppBackground(key)
                                    showBgDialog = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                            if (sel) Icon(Icons.Filled.Check, contentDescription = null, tint = primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBgDialog = false }) { Text("Đóng") } },
        )
    }

    // ── Dialog Phông chữ & cỡ chữ giao diện (toàn app — gồm cả font người dùng đã thêm) ──
    if (showUiFontDialog) {
        var selectedUiFont by remember { mutableStateOf(AppThemePref.uiFont) }
        var selectedScale by remember { mutableFloatStateOf(AppThemePref.uiFontScale) }
        var fontRefreshTick by remember { mutableIntStateOf(0) }
        val allUiFonts =
            remember(fontRefreshTick) {
                UiFontOptions + UserFonts.list().map { "file:$it" to it.substringBeforeLast('.') }
            }
        val previewFamily = uiFontFamily(selectedUiFont)
        AlertDialog(
            onDismissRequest = { showUiFontDialog = false },
            title = { Text("Phông chữ & cỡ chữ giao diện") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Khung xem trước trực tiếp
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Thư viện · Cài đặt",
                                fontFamily = previewFamily,
                                fontSize = (17f * selectedScale).sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "Cẩu Tại Võ Đạo Thế Giới Thành Thánh — Đang đọc 726/1073",
                                fontFamily = previewFamily,
                                fontSize = (13f * selectedScale).sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Kích thước chữ giao diện", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${(selectedScale * 100).roundToInt()}%",
                            fontWeight = FontWeight.Bold,
                            color = primary,
                        )
                    }
                    Slider(
                        value = selectedScale,
                        onValueChange = { raw ->
                            selectedScale = ((raw * 20f).roundToInt() / 20f).coerceIn(0.85f, 1.35f)
                        },
                        valueRange = 0.85f..1.35f,
                        steps = 9,
                    )

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Chọn phông chữ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = {
                            openFontsFolder()
                            fontRefreshTick++
                        }) { Text("+ Thêm font") }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        allUiFonts.forEach { (key, label) ->
                            val sel = selectedUiFont == key
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) primary.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { selectedUiFont = key }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    label,
                                    fontFamily = uiFontFamily(key),
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (sel) Icon(Icons.Filled.Check, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    AppThemePref.updateUiFont(selectedUiFont)
                    AppThemePref.updateUiFontScale(selectedScale)
                    save(settings.copy(uiFont = selectedUiFont, uiFontScale = selectedScale))
                    showUiFontDialog = false
                }) { Text("Áp dụng") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        selectedUiFont = "system"
                        selectedScale = 1.0f
                    }) { Text("Mặc định") }
                    TextButton(onClick = { showUiFontDialog = false }) { Text("Hủy") }
                }
            },
        )
    }

    // ── Dialog Phông chữ & cỡ chữ đọc truyện (gồm đầy đủ font gốc + font người dùng thêm) ──
    if (showFontDialog) {
        var fontSize by remember(settings.readerFontSize) { mutableIntStateOf(settings.readerFontSize.coerceIn(12, 28)) }
        var fontKey by remember(settings.readerFont) { mutableStateOf(settings.readerFont) }
        var fontRefreshTick by remember { mutableIntStateOf(0) }
        val allReaderFonts = remember(fontRefreshTick) { ReaderFontKeys + UserFonts.list().map { "file:$it" } }
        val previewReaderFamily = readerFontFamily(fontKey)
        AlertDialog(
            onDismissRequest = { showFontDialog = false },
            title = { Text("Phông chữ & cỡ chữ đọc truyện") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Trần Trường Sinh khẽ mở mắt, ngoài cửa sổ gió nhẹ thổi qua tán cây xanh mát.",
                            fontFamily = previewReaderFamily,
                            fontSize = fontSize.coerceIn(14, 22).sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Kích thước chữ", style = MaterialTheme.typography.bodyMedium)
                        Text("${fontSize}sp", fontFamily = MonoFont(), fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = fontSize.toFloat(),
                        onValueChange = { fontSize = it.roundToInt().coerceIn(12, 28) },
                        valueRange = 12f..28f,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Chọn phông chữ đọc", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = {
                            openFontsFolder()
                            fontRefreshTick++
                        }) { Text("+ Thêm font") }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        allReaderFonts.forEach { key ->
                            val sel = fontKey == key
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) primary.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { fontKey = key }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    readerFontLabel(key),
                                    fontFamily = readerFontFamily(key),
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (sel) Icon(Icons.Filled.Check, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    save(settings.copy(readerFont = fontKey, readerFontSize = fontSize))
                    showFontDialog = false
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { showFontDialog = false }) { Text("Hủy") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp, start = 4.dp),
    )
}

@Composable
private fun UiStylePreviewCard(
    key: String,
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val isEink = key == "eink"
    val isGlass = key == "liquid_glass"
    val borderColor = if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val bgModifier =
        if (isGlass) {
            Modifier.background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFFE3F2FD),
                        Color(0xFFF3E5F5),
                        Color(0xFFFFE0B2),
                    ),
                ),
            )
        } else if (isEink) {
            Modifier.background(Color.White)
        } else if (key == "flat") {
            Modifier.background(Color(0xFFF8F9FA))
        } else {
            Modifier.background(Color(0xFFEEF5FA))
        }

    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Khung mô phỏng màn hình điện thoại thu nhỏ kiểu vBook
        Column(
            Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp))
                .then(bgModifier)
                .border(BorderStroke(if (selected) 2.dp else 1.dp, borderColor), RoundedCornerShape(12.dp))
                .padding(6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Thanh tiêu đề nhỏ
            Box(
                Modifier
                    .width(22.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isEink) Color.Black else Color(0xFF455A64)),
            )
            // 3 bìa sách mini
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                val covers =
                    if (isEink) {
                        listOf(Color.White, Color.White, Color.White)
                    } else {
                        listOf(accent, Color(0xFFE09F67), Color(0xFF5FA8A0))
                    }
                covers.forEach { c ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(c)
                            .then(if (isEink) Modifier.border(1.dp, Color.Black, RoundedCornerShape(3.dp)) else Modifier),
                    )
                }
            }
            // 2 thanh nội dung
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isEink) Color.White else Color.White.copy(alpha = 0.85f))
                    .then(if (isEink) Modifier.border(1.dp, Color.Black, RoundedCornerShape(4.dp)) else Modifier),
            )
            // Thanh bottom nav mini
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isEink) Color.White else Color.White.copy(alpha = 0.9f))
                    .then(if (isEink) Modifier.border(1.dp, Color.Black, RoundedCornerShape(6.dp)) else Modifier)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (isEink) Color.Black else accent))
                Box(Modifier.size(4.dp).clip(CircleShape).background(Color.Gray.copy(alpha = 0.4f)))
                Box(Modifier.size(4.dp).clip(CircleShape).background(Color.Gray.copy(alpha = 0.4f)))
            }
        }

        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )

        // Radio / Check circle kiểu vBook
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) accent else Color.Transparent)
                .border(1.5.dp, if (selected) accent else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun PersonalizationNavRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PersonalizationSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
