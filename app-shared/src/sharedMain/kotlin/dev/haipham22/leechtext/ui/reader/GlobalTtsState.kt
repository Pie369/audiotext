package dev.haipham22.leechtext.ui.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.models.Properties
import dev.haipham22.leechtext.models.Trash
import dev.haipham22.leechtext.plugin.PluginManager
import dev.haipham22.leechtext.plugin.js.loader.TextLoader
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.library.LibraryState
import dev.haipham22.leechtext.util.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath

/** CompositionLocal để Reader & mọi màn hình truy cập trình phát Audio toàn cục. */
val LocalGlobalTts = staticCompositionLocalOf<GlobalTtsState?> { null }

/** CompositionLocal để chuyển đổi nhanh cửa sổ Dọc / Ngang trên Windows Desktop (null trên iOS). */
val LocalWindowOrientationToggle = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Trình quản lý Audio TTS toàn cục (sống suốt vòng đời RootComponent):
 * - Vòng phát audio chạy trực tiếp bằng coroutine Kotlin độc lập với Compose recomposition →
 *   TRÊN iOS TIẾP TỤC PHÁT NỀN LIÊN TỤC KỂ CẢ KHI TẮT MÀN HÌNH HOẶC MỞ APP KHÁC!
 * - Đồng bộ Now Playing / Control Center / Màn hình khóa & nút tai nghe trên iOS.
 * - Tiếp tục phát ngay cả khi thoát khỏi chương truyện sang Thư viện / Nguồn / Lịch sử / Cài đặt.
 * - Chỉ dừng khi người dùng chủ động bấm Tạm dừng hoặc Đóng (×).
 */
class GlobalTtsState(
    val log: EngineLogger,
    val pluginManager: PluginManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null
    private var timerJob: Job? = null
    private var syncLibraryRef: LibraryState? = null
    private var playSerial = 0
    private var lastRawChapterText: String = ""
    private var consecutiveErrors = 0

    var active by mutableStateOf(false)
    var expanded by mutableStateOf(false)
    var playing by mutableStateOf(false)
        private set
    var book by mutableStateOf<Properties?>(null)
    var chapterIndex by mutableIntStateOf(0)
    var paragraphs by mutableStateOf<List<String>>(emptyList())
    internal var segments by mutableStateOf<List<TtsSegment>>(emptyList())
    var segIndex by mutableIntStateOf(0)
    var highlight by mutableStateOf<TtsHighlight?>(null)
    var loadingChapter by mutableStateOf(false)
    var trashRules by mutableStateOf<List<Trash>>(emptyList())
    var errorMsg by mutableStateOf<String?>(null)

    // Cấu hình TTS (lưu đồng bộ vào SettingsRepository)
    var rate by mutableFloatStateOf(SettingsRepository.load().ttsRate.coerceIn(0.5f, 4.0f))
    var pitch by mutableFloatStateOf(SettingsRepository.load().ttsPitch.coerceIn(0.5f, 3.0f))
    var splitMode by mutableStateOf(SettingsRepository.load().ttsSplitMode)
    var focusMode by mutableStateOf(SettingsRepository.load().ttsFocusMode)
    var maxChars by mutableIntStateOf(SettingsRepository.load().ttsMaxChars.coerceIn(100, 320))
    var selectedVoiceId by mutableStateOf(SettingsRepository.load().ttsVoice.ifBlank { "chillaudio:BV421_vivn_streaming" })
    var apiUrl by mutableStateOf(SettingsRepository.load().ttsApiUrl)
    var apiKey by mutableStateOf(SettingsRepository.load().ttsApiKey)

    // Hẹn giờ tắt (phút hoặc số chương)
    var timerSecondsLeft by mutableIntStateOf(0)
    var timerChaptersLeft by mutableIntStateOf(0)

    fun bindLibrary(lib: LibraryState) {
        syncLibraryRef = lib
    }

    private fun rebuildSegments(resetIndex: Boolean) {
        segments = buildTtsSegments(paragraphs, maxChars, splitBySentence = splitMode == "sentence")
        if (resetIndex) {
            segIndex = 0
        } else if (segments.isNotEmpty()) {
            segIndex = segIndex.coerceIn(0, segments.lastIndex)
        } else {
            segIndex = 0
        }
    }

    /** Bật/chuyển audio từ Reader: nếu đang phát đúng chương này thì bung/thu gọn; ngược lại bắt đầu phát. */
    fun toggleOrStart(
        targetBook: Properties,
        targetChapterIndex: Int,
        chapterText: String,
        rules: List<Trash>,
    ) {
        val sameTarget = active && book?.url == targetBook.url && chapterIndex == targetChapterIndex
        if (sameTarget) {
            expanded = !expanded
            return
        }
        book = targetBook
        chapterIndex = targetChapterIndex
        trashRules = rules
        lastRawChapterText = chapterText
        paragraphs = toParagraphs(chapterText, rules)
        rebuildSegments(resetIndex = true)
        highlight = null
        errorMsg = null
        active = true
        expanded = false
        playing = true
        if (paragraphs.isEmpty()) {
            loadChapterContent(targetBook, targetChapterIndex)
        } else {
            speakCurrentSegment()
        }
        updateNowPlayingInfo()
    }

    /** Đồng bộ khi Reader tải xong nội dung chương hiện tại hoặc thay đổi quy tắc Lọc rác. */
    fun syncChapterTextIfMatching(
        targetBook: Properties,
        targetChapterIndex: Int,
        chapterText: String,
        rules: List<Trash>,
    ) {
        if (!active) return
        if (book?.url == targetBook.url && chapterIndex == targetChapterIndex && chapterText.isNotBlank()) {
            val rulesChanged = trashRules != rules
            val textLoaded = paragraphs.isEmpty() || lastRawChapterText != chapterText
            if (textLoaded || rulesChanged) {
                lastRawChapterText = chapterText
                trashRules = rules
                paragraphs = toParagraphs(chapterText, rules)
                rebuildSegments(resetIndex = paragraphs.isEmpty() || textLoaded)
                if (playing) speakCurrentSegment()
            }
        }
    }

    fun setPlayingState(shouldPlay: Boolean) {
        if (playing == shouldPlay) return
        playing = shouldPlay
        if (shouldPlay) {
            errorMsg = null
            speakCurrentSegment()
            startTimerLoopIfNeeded()
        } else {
            playSerial++
            PlatformTts.stop()
        }
        updateNowPlayingInfo()
    }

    fun togglePlayPause() = setPlayingState(!playing)

    fun seekToSegment(newIdx: Int) {
        if (segments.isEmpty()) return
        segIndex = newIdx.coerceIn(0, segments.lastIndex)
        if (playing) {
            speakCurrentSegment()
        } else {
            val seg = segments[segIndex]
            highlight = TtsHighlight(seg.paragraphIndex, seg.charStart until seg.charEnd)
        }
    }

    fun nextSegmentOrChapter() {
        if (segIndex + 1 < segments.size) {
            seekToSegment(segIndex + 1)
        } else {
            val total = book?.chapList?.size ?: 0
            if (chapterIndex + 1 < total) {
                selectChapter(chapterIndex + 1, syncLibraryRef)
            }
        }
    }

    fun prevSegmentOrChapter() {
        if (segIndex > 0) {
            seekToSegment(segIndex - 1)
        } else if (chapterIndex > 0) {
            selectChapter(chapterIndex - 1, syncLibraryRef)
        }
    }

    fun applyTimer(
        minutes: Int,
        chapters: Int,
    ) {
        timerSecondsLeft = (minutes * 60).coerceAtLeast(0)
        timerChaptersLeft = chapters.coerceAtLeast(0)
        startTimerLoopIfNeeded()
    }

    private fun startTimerLoopIfNeeded() {
        timerJob?.cancel()
        if (timerSecondsLeft <= 0 || !playing) return
        timerJob =
            scope.launch {
                while (timerSecondsLeft > 0 && playing && active) {
                    delay(1000)
                    timerSecondsLeft--
                    if (timerSecondsLeft == 0) {
                        setPlayingState(false)
                    }
                }
            }
    }

    fun persistSettings(
        newVoice: String = selectedVoiceId,
        newRate: Float = rate,
        newPitch: Float = pitch,
        newSplitMode: String = splitMode,
        newFocusMode: Boolean = focusMode,
        newMaxChars: Int = maxChars,
        newApiUrl: String = apiUrl,
        newApiKey: String = apiKey,
    ) {
        val segChanged = (newSplitMode != splitMode) || (newMaxChars != maxChars)
        val audioChanged = (newVoice != selectedVoiceId) || (newRate != rate) || (newPitch != pitch) || segChanged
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
        if (segChanged) rebuildSegments(resetIndex = false)
        if (audioChanged && playing) {
            speakCurrentSegment()
        }
        updateNowPlayingInfo()
    }

    /** Cập nhật ngay quy tắc Lọc rác trên chương TTS đang phát mà không bị kẹt cache cũ. */
    fun updateTrashRules(rules: List<Trash>) {
        trashRules = rules
        if (!active || lastRawChapterText.isBlank()) return
        paragraphs = toParagraphs(lastRawChapterText, rules)
        rebuildSegments(resetIndex = false)
        if (playing) {
            speakCurrentSegment()
        }
    }

    /** Phát đoạn hiện tại — tự động gọi tiếp đoạn sau / chương sau độc lập với UI Compose (chạy nền 100% trên iOS!). */
    private fun speakCurrentSegment() {
        val serial = ++playSerial
        if (!active || !playing) return
        if (segments.isEmpty()) {
            highlight = null
            return
        }
        val isChill = selectedVoiceId.startsWith("chillaudio:")
        var idx = segIndex.coerceIn(0, segments.lastIndex)
        var spokenText: String? = null
        while (idx < segments.size) {
            val candidate = sanitizeTextForTts(segments[idx].text, isChillAudio = isChill)
            if (candidate != null) {
                spokenText = candidate
                break
            }
            // Tự động bỏ qua (skip) đoạn không có chữ/số (vd "!?", "......", "***", "---")
            idx++
        }
        if (spokenText == null || idx >= segments.size) {
            advanceToNextChapterOrStop()
            return
        }
        segIndex = idx
        val seg = segments[idx]
        errorMsg = null
        highlight = TtsHighlight(seg.paragraphIndex, seg.charStart until seg.charEnd)
        updateNowPlayingInfo()
        startTimerLoopIfNeeded()

        // Pre-fetch song song 3 phân đoạn kế tiếp (đã làm sạch) → bộ đệm 5–8 giây trước khi phát
        var prefetched = 0
        var scan = idx + 1
        while (scan < segments.size && prefetched < 3) {
            val cleanNext = sanitizeTextForTts(segments[scan].text, isChillAudio = isChill)
            if (cleanNext != null) {
                PlatformTts.prefetch(cleanNext, rate, selectedVoiceId)
                prefetched++
            }
            scan++
        }

        PlatformTts.speak(
            text = spokenText,
            rate = rate,
            voiceId = selectedVoiceId,
            pitch = pitch,
            onDone = {
                scope.launch {
                    if (!active || !playing || playSerial != serial) return@launch
                    consecutiveErrors = 0
                    advanceAfterSegment(idx)
                }
            },
            onError = { err ->
                scope.launch {
                    if (playSerial != serial) return@launch
                    consecutiveErrors++
                    val looksLikeRejectedSegment =
                        err.contains("từ chối", ignoreCase = true) ||
                            err.contains("400") ||
                            err.contains("empty", ignoreCase = true)
                    if (looksLikeRejectedSegment && consecutiveErrors <= 3 && idx + 1 < segments.size) {
                        log.add("[TTS] Bỏ qua đoạn bị từ chối #$idx: $err")
                        advanceAfterSegment(idx)
                    } else {
                        errorMsg = err
                        setPlayingState(false)
                    }
                }
            },
        )
    }

    private fun advanceAfterSegment(idx: Int) {
        if (idx + 1 < segments.size) {
            segIndex = idx + 1
            speakCurrentSegment()
        } else {
            advanceToNextChapterOrStop()
        }
    }

    private fun advanceToNextChapterOrStop() {
        if (timerChaptersLeft > 0) {
            timerChaptersLeft--
            if (timerChaptersLeft == 0) {
                setPlayingState(false)
                return
            }
        }
        val totalChaps = book?.chapList?.size ?: 0
        if (chapterIndex + 1 < totalChaps) {
            selectChapter(chapterIndex + 1, syncLibraryRef)
        } else {
            setPlayingState(false)
        }
    }

    private fun updateNowPlayingInfo() {
        val b = book
        if (!active || b == null) {
            PlatformTts.clearNowPlaying()
            return
        }
        val chapName = b.chapList?.getOrNull(chapterIndex)?.chapName ?: "Chương ${chapterIndex + 1}"
        PlatformTts.updateNowPlaying(
            title = b.name ?: "Audiotext",
            subtitle = chapName,
            playing = playing,
            rate = rate,
            onPlay = { scope.launch { setPlayingState(true) } },
            onPause = { scope.launch { setPlayingState(false) } },
            onNext = { scope.launch { nextSegmentOrChapter() } },
            onPrev = { scope.launch { prevSegmentOrChapter() } },
        )
    }

    /** Chuyển chương (từ nút >> / <<, Mục lục audio, hoặc tự động hết chương) — chạy kể cả khi tắt màn hình iOS! */
    fun selectChapter(
        targetIdx: Int,
        syncLibrary: LibraryState? = syncLibraryRef,
    ) {
        val currentBook = book ?: return
        val chapters = currentBook.chapList.orEmpty()
        if (targetIdx !in chapters.indices) return

        playSerial++
        PlatformTts.stop()
        chapterIndex = targetIdx
        highlight = null
        paragraphs = emptyList()
        segments = emptyList()
        segIndex = 0
        updateNowPlayingInfo()

        // Nếu người dùng đang mở đúng truyện đó trong Reader thì đồng bộ giao diện Reader theo luôn
        if (syncLibrary != null && syncLibrary.selected?.url == currentBook.url && syncLibrary.editingIndex != null) {
            syncLibrary.openChapter(targetIdx)
        }
        loadChapterContent(currentBook, targetIdx)
    }

    private fun loadChapterContent(
        targetBook: Properties,
        targetIdx: Int,
    ) {
        loadJob?.cancel()
        loadJob =
            scope.launch {
                loadingChapter = true
                try {
                    val chapter = targetBook.chapList?.getOrNull(targetIdx) ?: return@launch
                    val raw =
                        withContext(IoDispatcher) {
                            val fs = FileSystem.SYSTEM
                            val savePath = targetBook.savePath
                            val chapPath = if (!savePath.isNullOrBlank()) (savePath.toPath() / "raw" / "${chapter.id}.txt") else null
                            var text =
                                if (chapPath != null && fs.exists(chapPath)) {
                                    runCatching { fs.read(chapPath) { readUtf8() } }.getOrDefault("")
                                } else {
                                    ""
                                }
                            if (text.isBlank()) {
                                val plugin = pluginManager.get(targetBook.url ?: "")
                                if (plugin != null) {
                                    val fetched = TextLoader.with(plugin, log).load(chapter.url).orEmpty()
                                    if (fetched.isNotBlank()) {
                                        text = fetched
                                        if (chapPath != null && !savePath.isNullOrBlank()) {
                                            runCatching {
                                                fs.createDirectories(savePath.toPath() / "raw")
                                                fs.write(chapPath) { writeUtf8(fetched) }
                                            }
                                        }
                                        chapter.completed = true
                                    }
                                }
                            }
                            if (!savePath.isNullOrBlank()) {
                                runCatching {
                                    fs.write(savePath.toPath() / "lastread.txt") { writeUtf8(targetIdx.toString()) }
                                }
                            }
                            targetBook.url?.takeIf { it.isNotBlank() }?.let { bUrl ->
                                dev.haipham22.leechtext.action.GoogleDriveSyncService.pushReadingProgress(
                                    bookUrl = bUrl,
                                    bookName = targetBook.name.orEmpty(),
                                    chapterIndex = targetIdx,
                                    chapterName = chapter.chapName.orEmpty(),
                                    log = log,
                                )
                            }
                            text
                        }
                    if (book?.url == targetBook.url && chapterIndex == targetIdx) {
                        val rules = SettingsRepository.load().trash
                        lastRawChapterText = raw
                        trashRules = rules
                        paragraphs = toParagraphs(raw, rules)
                        rebuildSegments(resetIndex = true)
                        if (playing && active) {
                            speakCurrentSegment()
                        }
                    }
                    // Pre-fetch ngầm chương kế tiếp để chuyển chương tự động không khựng
                    val nextChapter = targetBook.chapList?.getOrNull(targetIdx + 1)
                    if (nextChapter != null) {
                        launch(IoDispatcher) {
                            runCatching {
                                val savePath = targetBook.savePath ?: return@runCatching
                                val nextPath = savePath.toPath() / "raw" / "${nextChapter.id}.txt"
                                if (!FileSystem.SYSTEM.exists(nextPath)) {
                                    val plugin = pluginManager.get(targetBook.url ?: "") ?: return@runCatching
                                    val nextRaw = TextLoader.with(plugin, log).load(nextChapter.url).orEmpty()
                                    if (nextRaw.isNotBlank()) {
                                        FileSystem.SYSTEM.createDirectories(savePath.toPath() / "raw")
                                        FileSystem.SYSTEM.write(nextPath) { writeUtf8(nextRaw) }
                                        nextChapter.completed = true
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    loadingChapter = false
                }
            }
    }

    /** Dừng hẳn và đóng trình phát Audio toàn cục. */
    fun close() {
        playSerial++
        loadJob?.cancel()
        timerJob?.cancel()
        PlatformTts.stop()
        PlatformTts.clearNowPlaying()
        active = false
        expanded = false
        playing = false
        highlight = null
        timerSecondsLeft = 0
        timerChaptersLeft = 0
    }
}
