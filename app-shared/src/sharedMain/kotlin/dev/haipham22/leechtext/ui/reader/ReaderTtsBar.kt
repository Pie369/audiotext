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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
        if (para.isEmpty()) return@forEachIndexed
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
            if (segText.isNotEmpty()) {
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
    val paragraphs = tts.paragraphs
    val chapterIndex = tts.chapterIndex
    val log = tts.log

    val initSettings = remember { SettingsRepository.load() }
    var rate by remember { mutableFloatStateOf(initSettings.ttsRate.coerceIn(0.5f, 4.0f)) }
    var pitch by remember { mutableFloatStateOf(initSettings.ttsPitch.coerceIn(0.5f, 3.0f)) }
    var splitMode by remember { mutableStateOf(initSettings.ttsSplitMode) }
    var focusMode by remember { mutableStateOf(initSettings.ttsFocusMode) }
    var maxChars by remember { mutableIntStateOf(initSettings.ttsMaxChars.coerceIn(100, 320)) }
    var selectedVoiceId by remember { mutableStateOf(initSettings.ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" }) }
    var apiUrl by remember { mutableStateOf(initSettings.ttsApiUrl) }
    var apiKey by remember { mutableStateOf(initSettings.ttsApiKey) }
    var voices by remember { mutableStateOf<List<TtsVoice>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeSheet by remember { mutableStateOf(TtsSheet.NONE) }

    // Hẹn giờ tắt (theo phút còn lại hoặc số chương còn lại)
    var timerSecondsLeft by remember { mutableIntStateOf(0) }
    var timerChaptersLeft by remember { mutableIntStateOf(0) }

    val segments =
        remember(paragraphs, maxChars, splitMode) {
            buildTtsSegments(paragraphs, maxChars, splitBySentence = splitMode == "sentence")
        }
    var segIndex by remember(book.url, chapterIndex) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        voices = withContext(IoDispatcher) { PlatformTts.listVoices() }
    }

    // Đếm ngược hẹn giờ theo phút
    LaunchedEffect(timerSecondsLeft, tts.playing) {
        if (timerSecondsLeft > 0 && tts.playing) {
            delay(1000)
            timerSecondsLeft--
            if (timerSecondsLeft == 0) {
                tts.playing = false
                PlatformTts.stop()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            PlatformTts.stop()
            tts.highlight = null
        }
    }

    // Vòng phát TTS từng câu + pre-fetch song song 3 câu tiếp theo (idx+1..idx+3) → 0ms khựng!
    LaunchedEffect(tts.playing, segIndex, book.url, chapterIndex, segments, rate, pitch, selectedVoiceId) {
        if (!tts.playing) {
            PlatformTts.stop()
            return@LaunchedEffect
        }
        if (segments.isEmpty()) {
            tts.highlight = null
            return@LaunchedEffect
        }
        val idx = segIndex.coerceIn(0, segments.lastIndex)
        if (idx != segIndex) {
            segIndex = idx
            return@LaunchedEffect
        }
        val seg = segments[idx]
        errorMsg = null
        tts.highlight = TtsHighlight(seg.paragraphIndex, seg.charStart until seg.charEnd)

        // Pre-fetch song song 3 phân đoạn tiếp theo → tạo bộ đệm 5–8 giây trước khi phát,
        // đảm bảo ChillAudio AI TTS không bao giờ bị khựng dù đọc ở tốc độ cao!
        for (ahead in 1..3) {
            val nextIdx = idx + ahead
            if (nextIdx < segments.size) {
                PlatformTts.prefetch(segments[nextIdx].text, rate, selectedVoiceId)
            }
        }

        PlatformTts.speak(
            text = seg.text,
            rate = rate,
            voiceId = selectedVoiceId,
            pitch = pitch,
            onDone = {
                scope.launch {
                    if (!tts.playing) return@launch
                    if (idx + 1 < segments.size) {
                        segIndex = idx + 1
                    } else {
                        // Hết chương hiện tại — kiểm tra hẹn giờ theo chương
                        if (timerChaptersLeft > 0) {
                            timerChaptersLeft--
                            if (timerChaptersLeft == 0) {
                                tts.playing = false
                                return@launch
                            }
                        }
                        if (chapterIndex + 1 < chapters.size) {
                            tts.selectChapter(chapterIndex + 1, syncLibrary)
                        } else {
                            tts.playing = false
                        }
                    }
                }
            },
            onError = { err ->
                scope.launch {
                    errorMsg = err
                    tts.playing = false
                }
            },
        )
    }

    fun persistTts(
        newVoice: String = selectedVoiceId,
        newRate: Float = rate,
        newPitch: Float = pitch,
        newSplitMode: String = splitMode,
        newFocusMode: Boolean = focusMode,
        newMaxChars: Int = maxChars,
        newApiUrl: String = apiUrl,
        newApiKey: String = apiKey,
    ) {
        selectedVoiceId = newVoice
        rate = newRate.coerceIn(0.5f, 4.0f)
        pitch = newPitch.coerceIn(0.5f, 3.0f)
        splitMode = newSplitMode
        focusMode = newFocusMode
        maxChars = newMaxChars.coerceIn(100, 320)
        apiUrl = newApiUrl
        apiKey = newApiKey
        val cur = SettingsRepository.load()
        SettingsRepository.save(
            cur.copy(
                ttsVoice = selectedVoiceId,
                ttsRate = rate,
                ttsPitch = pitch,
                ttsSplitMode = splitMode,
                ttsFocusMode = focusMode,
                ttsMaxChars = maxChars,
                ttsApiUrl = apiUrl,
                ttsApiKey = apiKey,
            ),
        )
    }

    if (!tts.expanded) {
        // ── Chế độ thu gọn (Mini Floating Pill kiểu vBook — KÉO THẢ TỰ DO tới mọi cạnh màn hình!) ──
        BoxWithConstraints(modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val maxWpx = with(density) { maxWidth.toPx() }
            val maxHpx = with(density) { maxHeight.toPx() }
            val pillWpx = with(density) { 196.dp.toPx() }
            val pillHpx = with(density) { 52.dp.toPx() }
            val marginPx = with(density) { 12.dp.toPx() }

            var offsetX by remember { mutableFloatStateOf(-1f) }
            var offsetY by remember { mutableFloatStateOf(-1f) }

            // Khởi tạo vị trí góc dưới trái (tránh thanh bottom bar); giữ nguyên vị trí đã kéo khi đổi kích thước
            val clampedX =
                (if (offsetX < 0f) marginPx else offsetX)
                    .coerceIn(marginPx, (maxWpx - pillWpx - marginPx).coerceAtLeast(marginPx))
            val clampedY =
                (if (offsetY < 0f) (maxHpx - pillHpx - with(density) { 74.dp.toPx() }) else offsetY)
                    .coerceIn(marginPx, (maxHpx - pillHpx - marginPx).coerceAtLeast(marginPx))

            Surface(
                modifier =
                Modifier
                    .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                    .pointerInput(maxWpx, maxHpx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val curX = if (offsetX < 0f) clampedX else offsetX
                            val curY = if (offsetY < 0f) clampedY else offsetY
                            offsetX = (curX + dragAmount.x).coerceIn(marginPx, (maxWpx - pillWpx - marginPx).coerceAtLeast(marginPx))
                            offsetY = (curY + dragAmount.y).coerceIn(marginPx, (maxHpx - pillHpx - marginPx).coerceAtLeast(marginPx))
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
                        CoverImage(book.cover, log = log, modifier = Modifier.fillMaxSize())
                    }
                    IconButton(onClick = { tts.playing = !tts.playing }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (tts.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Phát / Tạm dừng",
                        )
                    }
                    IconButton(
                        onClick = {
                            if (segIndex + 1 < segments.size) {
                                segIndex++
                            } else if (chapterIndex + 1 < chapters.size) {
                                tts.selectChapter(chapterIndex + 1, syncLibrary)
                            }
                        },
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
    } else {
        // ── Chế độ Full Audio Player (giống ảnh 2 vBook) ──
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top bar: Thu gọn (⌄) | Đọc cùng chữ | Đóng (×)
                Row(
                    Modifier.fillMaxWidth(),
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
                        onValueChange = { segIndex = it.roundToInt().coerceIn(0, maxIdx) },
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
                        onClick = { if (segIndex > 0) segIndex-- },
                        enabled = segIndex > 0,
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "Đoạn trước")
                    }
                    IconButton(
                        onClick = { tts.playing = !tts.playing },
                        modifier = Modifier.size(68.dp).clip(CircleShape).background(VBookBlue),
                    ) {
                        Icon(
                            if (tts.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Phát / Tạm dừng",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    IconButton(
                        onClick = { if (segIndex + 1 < segments.size) segIndex++ },
                        enabled = segIndex + 1 < segments.size,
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
                    shape = RoundedCornerShape(20.dp),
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
                    timerSecondsLeft = mins * 60
                    timerChaptersLeft = chaps
                    activeSheet = TtsSheet.NONE
                },
                onDismiss = { activeSheet = TtsSheet.NONE },
            )
        }

        TtsSheet.SPEED -> {
            TtsSpeedDialog(
                rate = rate,
                pitch = pitch,
                onRateChange = { r -> persistTts(newRate = r) },
                onPitchChange = { p -> persistTts(newPitch = p) },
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
                    persistTts(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cài đặt TTS chi tiết") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("TTS & Giọng đọc (${voices.size} giọng)", style = MaterialTheme.typography.labelLarge)
                voices.forEach { v ->
                    val sel = v.id == voice
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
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
