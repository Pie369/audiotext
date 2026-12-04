package dev.haipham22.leechtext.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AccessAlarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.models.Chapter
import dev.haipham22.leechtext.models.Properties
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.components.atoms.CoverImage
import dev.haipham22.leechtext.ui.library.LibraryState
import dev.haipham22.leechtext.ui.theme.MonoFont
import dev.haipham22.leechtext.util.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Vị trí đoạn & câu đang được TTS đọc — dùng để tô màu highlight ngay trong trình đọc. */
data class TtsHighlight(
    val paragraphIndex: Int,
    val charRange: IntRange,
)

/** 1 phân đoạn câu TTS ánh xạ chính xác vào vị trí ký tự trong đoạn văn bản. */
internal data class TtsSegment(
    val paragraphIndex: Int,
    val charStart: Int,
    val charEnd: Int,
    val text: String,
)

private val INVISIBLE_TTS_CHARS = Regex("[\\u200B-\\u200D\\uFEFF\\u2060\\u00AD]")
private val ELLIPSIS_END_REGEX = Regex("(?:\\.{3,}|…+)\\s*$")
private val ELLIPSIS_MID_REGEX = Regex("(?:\\.{3,}|…+)")
private val MULTI_EXCLAIM_Q_REGEX = Regex("[!?？！]{2,}")
private val DECORATIVE_RUN_REGEX = Regex("[*=~_\\-—–]{2,}")
private val LEADING_SPECIAL_REGEX = Regex("""^[\s"'“”‘’«»「」『』【】\[\]()（）<>《》*\-—–_~#@|•·,.;:!?？！]+""")
private val TRAILING_QUOTE_NOISE_REGEX = Regex("""["'“”‘’«»「」『』【】\[\]()（）<>《》*\-—–_~#@|•·]+$""")

/**
 * Tiền xử lý văn bản chuyên biệt trước khi gửi sang TTS Engine (đặc biệt ChillAudio TTS)
 * mà KHÔNG làm thay đổi văn bản hiển thị hay highlight trên UI Reader:
 * - Bước 1: Loại ký tự ẩn Unicode; nếu KHÔNG chứa bất kỳ chữ cái hoặc chữ số nào (vd "!?", "......", "***", "---")
 *   → trả về null để trình phát TTS tự động bỏ qua (skip) đoạn này.
 * - Bước 2: Rút gọn dấu chấm lửng (... / …) thành dấu phẩy/chấm tự nhiên, gọn cụm "!?" lặp,
 *   strip ngoặc kép/ký tự đặc biệt trơ trọi ở đầu/cuối câu.
 */
internal fun sanitizeTextForTts(
    rawParagraph: String,
    isChillAudio: Boolean = false,
): String? {
    var s =
        rawParagraph
            .replace('\u00A0', ' ')
            .replace(INVISIBLE_TTS_CHARS, "")
            .trim()
    if (!s.any { it.isLetterOrDigit() }) return null

    s = s.replace(LEADING_SPECIAL_REGEX, "")
    s = s.replace(TRAILING_QUOTE_NOISE_REGEX, "")
    if (isChillAudio) {
        // Bỏ ngoặc kép/ngoặc đơn lẻ dễ gây ChillAudio 400
        s = s.replace(Regex("""["“”‘’«»「」『』]"""), "")
    }
    s = s.replace(ELLIPSIS_END_REGEX, ".")
    s = s.replace(ELLIPSIS_MID_REGEX, ", ")
    s =
        s.replace(MULTI_EXCLAIM_Q_REGEX) { m ->
            if (m.value.contains('?') || m.value.contains('？')) "?" else "!"
        }
    s = s.replace(DECORATIVE_RUN_REGEX, " ")
    s = s.replace(Regex("\\s+"), " ").trim()
    return s.takeIf { it.any { ch -> ch.isLetterOrDigit() } }
}

/** Chia danh sách đoạn thành các phân đoạn <= [maxChars] ký tự, giữ chính xác offset để tô màu. */
internal fun buildTtsSegments(
    paragraphs: List<String>,
    maxChars: Int,
    splitBySentence: Boolean = false,
): List<TtsSegment> {
    val limit = maxChars.coerceIn(100, 320)
    val result = mutableListOf<TtsSegment>()
    paragraphs.forEachIndexed { pIdx, rawPara ->
        val para = rawPara.trim()
        if (para.isEmpty() || sanitizeTextForTts(para) == null) return@forEachIndexed
        var start = 0
        while (start < para.length) {
            while (start < para.length && para[start].isWhitespace()) start++
            if (start >= para.length) break
            val remaining = para.length - start
            val end =
                if (splitBySentence) {
                    val maxEnd = (start + limit).coerceAtMost(para.length)
                    val slice = para.substring(start, maxEnd)
                    val firstSent = slice.indexOfAny(charArrayOf('.', '!', '?', ';', '\n')).takeIf { it > 12 }
                    if (firstSent != null) {
                        start + firstSent + 1
                    } else if (remaining <= limit) {
                        para.length
                    } else {
                        val sp = slice.lastIndexOf(' ').takeIf { it > 25 }
                        start + ((sp)?.plus(1) ?: limit)
                    }
                } else if (remaining <= limit) {
                    para.length
                } else {
                    val slice = para.substring(start, start + limit)
                    val punc = slice.lastIndexOfAny(charArrayOf('.', '!', '?', ';', '\n', ',')).takeIf { it > 25 }
                    val sp = slice.lastIndexOf(' ').takeIf { it > 25 }
                    start + ((punc ?: sp)?.plus(1) ?: limit)
                }
            val segText = para.substring(start, end).trim()
            if (segText.isNotEmpty() && sanitizeTextForTts(segText) != null) {
                result.add(TtsSegment(pIdx, start, end, segText))
            }
            start = end
        }
    }
    return result
}

private enum class TtsSheet { NONE, TOC, TIMER, SPEED, SETTINGS }

private val VBookBlue = Color(0xFF1992E6)

/**
 * Giao diện Nghe Audio (TTS) đầy đủ kiểu vBook:
 * - Chế độ thu gọn (Mini Floating Pill) vừa nghe vừa đọc cùng lúc + tô màu câu đang đọc.
 * - Chế độ Full Audio Player: bìa truyện, thanh tua tiến trình, 5 nút điều khiển,
 *   Mục lục, Hẹn giờ (phút / số chương), Tốc độ (0.5x – 4.0x), Cài đặt TTS chi tiết.
 */
@Suppress("LongMethod", "LongParameterList")
@Composable
internal fun ReaderTtsOverlay(
    tts: GlobalTtsState,
    syncLibrary: LibraryState,
    modifier: Modifier = Modifier,
) {
    val book = tts.book ?: return
    if (!tts.active) return
    val chapters = book.chapList.orEmpty()
    val chapterIndex = tts.chapterIndex
    val log = tts.log
    val segments = tts.segments
    val segIndex = tts.segIndex
    val rate = tts.rate
    val pitch = tts.pitch
    val splitMode = tts.splitMode
    val focusMode = tts.focusMode
    val maxChars = tts.maxChars
    val selectedVoiceId = tts.selectedVoiceId
    val apiUrl = tts.apiUrl
    val apiKey = tts.apiKey
    val timerSecondsLeft = tts.timerSecondsLeft
    val timerChaptersLeft = tts.timerChaptersLeft
    val errorMsg = tts.errorMsg
    val accentBlue = MaterialTheme.colorScheme.primary

    var voices by remember { mutableStateOf<List<TtsVoice>>(emptyList()) }
    var activeSheet by remember { mutableStateOf(TtsSheet.NONE) }

    LaunchedEffect(Unit) {
        voices = withContext(IoDispatcher) { PlatformTts.listVoices() }
    }

    // Lưu ý quan trọng cho iOS chạy nền:
    // Toàn bộ vòng phát TTS, prefetch 3 đoạn, hẹn giờ tắt và chuyển chương tự động đã chạy trong
    // GlobalTtsState.scope (không phụ thuộc Compose LaunchedEffect/CADisplayLink), nên audio
    // tiếp tục phát mượt mà kể cả khi khóa màn hình iPhone hoặc chuyển sang ứng dụng khác!

    if (!tts.expanded) {
        // ── Chế độ thu gọn (Mini Floating Pill kiểu vBook — KÉO THẢ TỰ DO tới mọi cạnh màn hình!) ──
        BoxWithConstraints(modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val maxWpx = with(density) { maxWidth.toPx() }
            val maxHpx = with(density) { maxHeight.toPx() }
            val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
            val bottomInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            val pillWpx = with(density) { 196.dp.toPx() }
            val pillHpx = with(density) { 52.dp.toPx() }
            val marginPx = with(density) { 12.dp.toPx() }
            val minY = topInsetPx + marginPx
            val maxY = (maxHpx - pillHpx - bottomInsetPx - marginPx).coerceAtLeast(minY)

            var offsetX by remember { mutableFloatStateOf(-1f) }
            var offsetY by remember { mutableFloatStateOf(-1f) }

            // Khởi tạo vị trí góc dưới trái (tránh thanh bottom bar & Dynamic Island); giữ nguyên vị trí đã kéo
            val clampedX =
                (if (offsetX < 0f) marginPx else offsetX)
                    .coerceIn(marginPx, (maxWpx - pillWpx - marginPx).coerceAtLeast(marginPx))
            val clampedY =
                (if (offsetY < 0f) (maxY - with(density) { 64.dp.toPx() }) else offsetY)
                    .coerceIn(minY, maxY)

            Surface(
                modifier =
                Modifier
                    .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                    .pointerInput(maxWpx, maxHpx, minY, maxY) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val curX = if (offsetX < 0f) clampedX else offsetX
                            val curY = if (offsetY < 0f) clampedY else offsetY
                            offsetX = (curX + dragAmount.x).coerceIn(marginPx, (maxWpx - pillWpx - marginPx).coerceAtLeast(marginPx))
                            offsetY = (curY + dragAmount.y).coerceIn(minY, maxY)
                        }
                    },
                shape = RoundedCornerShape(32.dp),
                tonalElevation = 10.dp,
                shadowElevation = 10.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            ) {
                Row(
                    Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // Tay nắm kéo thả trực quan
                    Icon(
                        Icons.Filled.DragIndicator,
                        contentDescription = "Kéo để di chuyển",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp),
                    )
                    // Ảnh bìa tròn — bấm để mở Full Audio Player từ bất kỳ tab nào
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { tts.expanded = true },
                    ) {
                        CoverImage(book.cover, log = log, modifier = Modifier.fillMaxSize(), refererOrigin = book.url)
                    }
                    IconButton(onClick = { tts.togglePlayPause() }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (tts.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Phát / Tạm dừng",
                        )
                    }
                    IconButton(
                        onClick = { tts.nextSegmentOrChapter() },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Filled.FastForward, contentDescription = "Đoạn tiếp theo")
                    }
                    IconButton(
                        onClick = { tts.close() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Đóng TTS", modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    } else if (dev.haipham22.leechtext.ui.theme.AppThemePref.drivingMode) {
        // ── Chế độ lái xe: nút khổng lồ dễ chạm + tự giảm độ sáng sau 30 giây không chạm ──
        var lastInteraction by remember { mutableIntStateOf(0) }
        var dimmed by remember { mutableStateOf(false) }
        val dimEnabled = dev.haipham22.leechtext.ui.theme.AppThemePref.drivingDimScreen
        LaunchedEffect(lastInteraction, dimEnabled) {
            dimmed = false
            if (dimEnabled) {
                delay(30_000)
                dimmed = true
            }
        }
        Box(modifier = modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = {
                            lastInteraction++
                            tts.expanded = false
                        }) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Thu gọn")
                        }
                        OutlinedButton(onClick = {
                            lastInteraction++
                            tts.close()
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Đóng")
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "CHẾ ĐỘ LÁI XE",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentBlue,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            book.name ?: "Audiotext",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val chapName = chapters.getOrNull(chapterIndex)?.chapName ?: "Chương ${chapterIndex + 1}"
                        Text(
                            chapName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Nút Phát / Tạm dừng cực lớn
                    IconButton(
                        onClick = {
                            lastInteraction++
                            tts.togglePlayPause()
                        },
                        modifier = Modifier.size(124.dp).clip(CircleShape).background(accentBlue),
                    ) {
                        Icon(
                            if (tts.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Phát / Tạm dừng",
                            tint = Color.White,
                            modifier = Modifier.size(64.dp),
                        )
                    }

                    // 2 nút Chương trước / Chương sau lớn
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Button(
                            onClick = {
                                lastInteraction++
                                if (chapterIndex > 0) tts.selectChapter(chapterIndex - 1, syncLibrary)
                            },
                            enabled = chapterIndex > 0,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f).height(76.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                        ) {
                            Icon(Icons.Filled.FastRewind, contentDescription = null, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Chương trước", style = MaterialTheme.typography.titleMedium)
                        }
                        Button(
                            onClick = {
                                lastInteraction++
                                if (chapterIndex + 1 < chapters.size) tts.selectChapter(chapterIndex + 1, syncLibrary)
                            },
                            enabled = chapterIndex + 1 < chapters.size,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f).height(76.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
                        ) {
                            Text("Chương sau", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Filled.FastForward, contentDescription = null, modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }
            if (dimmed) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.82f))
                        .clickable {
                            dimmed = false
                            lastInteraction++
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Đang giảm độ sáng · Chạm màn hình để sáng lại",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
            }
        }
    } else {
        // ── Chế độ Full Audio Player (chuẩn safe-area Dynamic Island iPhone + kiểu vBook) ──
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top bar: Thu gọn (⌄) | Đọc cùng chữ | Đóng (×) — nằm trọn dưới Dynamic Island
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { tts.expanded = false },
                        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Thu gọn")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = { tts.expanded = false },
                            modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        ) {
                            Icon(Icons.Filled.Headphones, contentDescription = "Vừa nghe vừa đọc")
                        }
                        IconButton(
                            onClick = { tts.close() },
                            modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Đóng")
                        }
                    }
                }

                // Cover + Tên sách + Tác giả
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CoverImage(
                        book.cover,
                        log = log,
                        modifier = Modifier.size(width = 200.dp, height = 260.dp).clip(RoundedCornerShape(16.dp)),
                        refererOrigin = book.url,
                    )
                    Text(
                        book.name ?: "Audiotext",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    book.author?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }

                // Thanh tua tiến trình + tên chương + trạng thái
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val maxIdx = (segments.size - 1).coerceAtLeast(1)
                    Slider(
                        value = segIndex.coerceIn(0, maxIdx).toFloat(),
                        onValueChange = { tts.seekToSegment(it.roundToInt().coerceIn(0, maxIdx)) },
                        valueRange = 0f..maxIdx.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val chapName = chapters.getOrNull(chapterIndex)?.chapName ?: "Chương ${chapterIndex + 1}"
                    Text(
                        chapName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val timerBadge =
                        when {
                            timerSecondsLeft > 0 -> " · Hẹn giờ ${timerSecondsLeft / 60}:${(timerSecondsLeft % 60).toString().padStart(2, '0')}"
                            timerChaptersLeft > 0 -> " · Còn $timerChaptersLeft chương"
                            else -> ""
                        }
                    Text(
                        "Đọc trực tiếp (${segIndex + 1}/${segments.size.coerceAtLeast(1)})$timerBadge",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    errorMsg?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }

                // 5 nút điều khiển phát: << |< [PLAY] >| >>
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { if (chapterIndex > 0) tts.selectChapter(chapterIndex - 1, syncLibrary) },
                        enabled = chapterIndex > 0,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Filled.FastRewind, contentDescription = "Chương trước")
                    }
                    IconButton(
                        onClick = { tts.prevSegmentOrChapter() },
                        enabled = segIndex > 0 || chapterIndex > 0,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "Đoạn trước")
                    }
                    IconButton(
                        onClick = { tts.togglePlayPause() },
                        modifier = Modifier.size(68.dp).clip(CircleShape).background(accentBlue),
                    ) {
                        Icon(
                            if (tts.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Phát / Tạm dừng",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    IconButton(
                        onClick = { tts.nextSegmentOrChapter() },
                        enabled = segIndex + 1 < segments.size || chapterIndex + 1 < chapters.size,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Đoạn sau")
                    }
                    IconButton(
                        onClick = { if (chapterIndex + 1 < chapters.size) tts.selectChapter(chapterIndex + 1, syncLibrary) },
                        enabled = chapterIndex + 1 < chapters.size,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Filled.FastForward, contentDescription = "Chương sau")
                    }
                }

                // Thanh chức năng dưới cùng kiểu vBook: Mục lục | Hẹn giờ | Tốc độ | Cài đặt
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerActionTab(Icons.AutoMirrored.Filled.FormatListBulleted, "Mục lục") {
                            activeSheet = TtsSheet.TOC
                        }
                        PlayerActionTab(
                            Icons.Filled.AccessAlarm,
                            if (timerSecondsLeft > 0 || timerChaptersLeft > 0) "Đang hẹn" else "Hẹn giờ",
                        ) {
                            activeSheet = TtsSheet.TIMER
                        }
                        PlayerActionTab(
                            Icons.Filled.Speed,
                            "${((rate * 10).roundToInt() / 10.0)}x",
                        ) {
                            activeSheet = TtsSheet.SPEED
                        }
                        PlayerActionTab(Icons.Filled.Settings, "Cài đặt") {
                            activeSheet = TtsSheet.SETTINGS
                        }
                    }
                }
            }
        }
    }

    // ── Các hộp thoại con: Mục lục, Hẹn giờ, Tốc độ (0.5x–4.0x), Cài đặt TTS chi tiết ──
    when (activeSheet) {
        TtsSheet.TOC -> {
            TtsTocDialog(
                chapters = chapters,
                currentIndex = chapterIndex,
                onSelect = { idx ->
                    activeSheet = TtsSheet.NONE
                    tts.selectChapter(idx, syncLibrary)
                },
                onDismiss = { activeSheet = TtsSheet.NONE },
            )
        }

        TtsSheet.TIMER -> {
            TtsTimerDialog(
                currentMinutes = timerSecondsLeft / 60,
                currentChapters = timerChaptersLeft,
                onApply = { mins, chaps ->
                    tts.applyTimer(mins, chaps)
                    activeSheet = TtsSheet.NONE
                },
                onDismiss = { activeSheet = TtsSheet.NONE },
            )
        }

        TtsSheet.SPEED -> {
            TtsSpeedDialog(
                rate = rate,
                pitch = pitch,
                onRateChange = { r -> tts.persistSettings(newRate = r) },
                onPitchChange = { p -> tts.persistSettings(newPitch = p) },
                onDismiss = { activeSheet = TtsSheet.NONE },
            )
        }

        TtsSheet.SETTINGS -> {
            TtsDetailSettingsDialog(
                voices = voices,
                selectedVoiceId = selectedVoiceId,
                rate = rate,
                pitch = pitch,
                splitMode = splitMode,
                focusMode = focusMode,
                maxChars = maxChars,
                apiUrl = apiUrl,
                apiKey = apiKey,
                onSave = { v, r, p, sm, fm, mc, u, k ->
                    tts.persistSettings(
                        newVoice = v,
                        newRate = r,
                        newPitch = p,
                        newSplitMode = sm,
                        newFocusMode = fm,
                        newMaxChars = mc,
                        newApiUrl = u,
                        newApiKey = k,
                    )
                    activeSheet = TtsSheet.NONE
                },
                onDismiss = { activeSheet = TtsSheet.NONE },
            )
        }

        TtsSheet.NONE -> Unit
    }
}

@Composable
private fun PlayerActionTab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TtsTocDialog(
    chapters: List<Chapter>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    // Tự cuộn ngay tới chương đang nghe để dễ tìm các chương lân cận (giống vBook)
    val listState =
        androidx.compose.foundation.lazy.rememberLazyListState(
            initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0),
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mục lục (${chapters.size} chương)") },
        text = {
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                itemsIndexed(chapters) { idx, ch ->
                    val current = idx == currentIndex
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(idx) }
                            .background(if (current) VBookBlue.copy(alpha = 0.12f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            ch.chapName ?: "Chương ${idx + 1}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                            color = if (current) VBookBlue else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TtsTimerDialog(
    currentMinutes: Int,
    currentChapters: Int,
    onApply: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selMins by remember { mutableIntStateOf(currentMinutes) }
    var selChaps by remember { mutableIntStateOf(currentChapters) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hẹn giờ tắt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Không hẹn giờ", 15 to "15 phút", 30 to "30 phút", 60 to "60 phút", 90 to "90 phút").forEach { (m, label) ->
                        FilterChip(
                            selected = selMins == m && selChaps == 0,
                            onClick = {
                                selMins = m
                                selChaps = 0
                            },
                            label = { Text(label) },
                        )
                    }
                }
                Text("Hoặc sau mỗi chương", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5, 10).forEach { c ->
                        FilterChip(
                            selected = selChaps == c,
                            onClick = {
                                selChaps = c
                                selMins = 0
                            },
                            label = { Text("$c chương") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selMins, selChaps) },
                colors = ButtonDefaults.buttonColors(containerColor = VBookBlue),
            ) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
    )
}

@Composable
private fun TtsSpeedDialog(
    rate: Float,
    pitch: Float,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var curRate by remember { mutableFloatStateOf(rate) }
    var curPitch by remember { mutableFloatStateOf(pitch) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tốc độ & Độ cao giọng đọc") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Tốc độ", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            curRate = ((curRate - 0.1f).coerceIn(0.5f, 4.0f) * 10).roundToInt() / 10f
                            onRateChange(curRate)
                        }) { Text("−", style = MaterialTheme.typography.titleMedium) }
                        Text("${((curRate * 10).roundToInt() / 10.0)}x", fontFamily = MonoFont(), fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            curRate = ((curRate + 0.1f).coerceIn(0.5f, 4.0f) * 10).roundToInt() / 10f
                            onRateChange(curRate)
                        }) { Text("+", style = MaterialTheme.typography.titleMedium) }
                        IconButton(onClick = {
                            curRate = 1.0f
                            onRateChange(1.0f)
                        }) { Icon(Icons.Filled.Refresh, contentDescription = "Mặc định 1.0x", modifier = Modifier.size(18.dp)) }
                    }
                }
                Slider(
                    value = curRate,
                    onValueChange = { curRate = (it * 10).roundToInt() / 10f },
                    onValueChangeFinished = { onRateChange(curRate) },
                    valueRange = 0.5f..4.0f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0.5x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("4.0x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                HorizontalDivider()

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Độ cao", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            curPitch = ((curPitch - 0.1f).coerceIn(0.5f, 3.0f) * 10).roundToInt() / 10f
                            onPitchChange(curPitch)
                        }) { Text("−", style = MaterialTheme.typography.titleMedium) }
                        Text("${((curPitch * 10).roundToInt() / 10.0)}", fontFamily = MonoFont(), fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            curPitch = ((curPitch + 0.1f).coerceIn(0.5f, 3.0f) * 10).roundToInt() / 10f
                            onPitchChange(curPitch)
                        }) { Text("+", style = MaterialTheme.typography.titleMedium) }
                        IconButton(onClick = {
                            curPitch = 1.0f
                            onPitchChange(1.0f)
                        }) { Icon(Icons.Filled.Refresh, contentDescription = "Mặc định 1.0", modifier = Modifier.size(18.dp)) }
                    }
                }
                Slider(
                    value = curPitch,
                    onValueChange = { curPitch = (it * 10).roundToInt() / 10f },
                    onValueChangeFinished = { onPitchChange(curPitch) },
                    valueRange = 0.5f..3.0f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0.5", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("3.0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongParameterList", "LongMethod")
@Composable
private fun TtsDetailSettingsDialog(
    voices: List<TtsVoice>,
    selectedVoiceId: String,
    rate: Float,
    pitch: Float,
    splitMode: String,
    focusMode: Boolean,
    maxChars: Int,
    apiUrl: String,
    apiKey: String,
    onSave: (String, Float, Float, String, Boolean, Int, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var voice by remember { mutableStateOf(selectedVoiceId) }
    var curRate by remember { mutableFloatStateOf(rate) }
    var curPitch by remember { mutableFloatStateOf(pitch) }
    var curSplitMode by remember { mutableStateOf(splitMode) }
    var curFocusMode by remember { mutableStateOf(focusMode) }
    var curMaxChars by remember { mutableIntStateOf(maxChars) }
    var curApiUrl by remember { mutableStateOf(apiUrl) }
    var curApiKey by remember { mutableStateOf(apiKey) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun engineOf(voiceId: String): String =
        when {
            voiceId.startsWith("chillaudio:") -> "chillaudio"
            voiceId.startsWith("google:") -> "google"
            voiceId.startsWith("openai:") -> "openai"
            else -> "system"
        }

    var selectedEngine by remember { mutableStateOf(engineOf(selectedVoiceId)) }
    val engineOptions =
        listOf(
            Triple("chillaudio", "ChillAudio TTS", "Online"),
            Triple("system", "Hệ thống", "Offline"),
            Triple("google", "Google TTS", "Online"),
            Triple("openai", "OpenAI / AI TTS", "Online"),
        )
    val filteredVoices =
        voices.filter { v ->
            when (selectedEngine) {
                "chillaudio" -> v.id.startsWith("chillaudio:")
                "google" -> v.id.startsWith("google:")
                "openai" -> v.id.startsWith("openai:")
                else -> v.id.startsWith("system:") || (!v.id.startsWith("chillaudio:") && !v.id.startsWith("google:") && !v.id.startsWith("openai:"))
            }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cài đặt TTS") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // ── Chọn mô hình / bộ đọc TTS kiểu vBook (Hệ thống Offline / ChillAudio Online / Google / OpenAI) ──
                Text("TTS (Bộ đọc)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    engineOptions.forEach { (key, label, badge) ->
                        val sel = selectedEngine == key
                        FilterChip(
                            selected = sel,
                            onClick = {
                                selectedEngine = key
                                val firstForEngine =
                                    voices.firstOrNull { engineOf(it.id) == key }
                                if (firstForEngine != null) {
                                    voice = firstForEngine.id
                                }
                            },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(label)
                                    Text(
                                        badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (badge == "Online") VBookBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Giọng đọc", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VBookBlue.copy(alpha = 0.14f),
                    ) {
                        Text(
                            "${filteredVoices.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = VBookBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                filteredVoices.forEach { v ->
                    val sel = v.id == voice
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) VBookBlue.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { voice = v.id }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            v.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            color = if (sel) VBookBlue else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(v.lang, fontFamily = MonoFont(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                HorizontalDivider()
                Text("Chia nội dung", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = curSplitMode == "paragraph",
                        onClick = { curSplitMode = "paragraph" },
                        label = { Text("Theo đoạn") },
                    )
                    FilterChip(
                        selected = curSplitMode == "sentence",
                        onClick = { curSplitMode = "sentence" },
                        label = { Text("Theo câu") },
                    )
                }

                Text("Độ dài tối đa mỗi đoạn (ký tự)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(150, 200, 260, 300).forEach { len ->
                        FilterChip(
                            selected = curMaxChars == len,
                            onClick = { curMaxChars = len },
                            label = { Text("$len") },
                        )
                    }
                }

                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tốc độ", style = MaterialTheme.typography.labelLarge)
                    Text("${((curRate * 10).roundToInt() / 10.0)}x", fontFamily = MonoFont())
                }
                Slider(
                    value = curRate,
                    onValueChange = { curRate = (it * 10).roundToInt() / 10f },
                    valueRange = 0.5f..4.0f,
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Độ cao", style = MaterialTheme.typography.labelLarge)
                    Text("${((curPitch * 10).roundToInt() / 10.0)}", fontFamily = MonoFont())
                }
                Slider(
                    value = curPitch,
                    onValueChange = { curPitch = (it * 10).roundToInt() / 10f },
                    valueRange = 0.5f..3.0f,
                )

                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Chế độ tập trung", style = MaterialTheme.typography.labelLarge)
                    androidx.compose.material3.Switch(
                        checked = curFocusMode,
                        onCheckedChange = { curFocusMode = it },
                    )
                }

                if (voice.startsWith("openai:")) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = curApiUrl,
                        onValueChange = { curApiUrl = it },
                        label = { Text("AI TTS API URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = curApiKey,
                        onValueChange = { curApiKey = it },
                        label = { Text("API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Button(
                    onClick = {
                        testing = true
                        PlatformTts.speak(
                            text = "Xin chào, đây là giọng đọc truyện AI tiếng Việt của Audiotext.",
                            rate = curRate,
                            voiceId = voice,
                            pitch = curPitch,
                            onDone = { scope.launch { testing = false } },
                            onError = { scope.launch { testing = false } },
                        )
                    },
                    enabled = !testing,
                    colors = ButtonDefaults.buttonColors(containerColor = VBookBlue),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (testing) "Đang đọc thử…" else "Nghe thử")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(voice, curRate, curPitch, curSplitMode, curFocusMode, curMaxChars, curApiUrl, curApiKey) }) {
                Text("Lưu")
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Hủy") } },
    )
}
