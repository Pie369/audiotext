package dev.haipham22.leechtext.ui.reader

import androidx.compose.runtime.getValue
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
 * - Tiếp tục phát ngay cả khi thoát khỏi chương truyện sang Thư viện / Nguồn / Lịch sử / Cài đặt.
 * - Chỉ dừng khi người dùng chủ động bấm Tạm dừng hoặc Đóng (×).
 * - Tự động tải chương tiếp theo (từ ổ cứng hoặc online) + pre-fetch chương kế tiếp.
 */
class GlobalTtsState(
    val log: EngineLogger,
    val pluginManager: PluginManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null

    var active by mutableStateOf(false)
    var expanded by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var book by mutableStateOf<Properties?>(null)
    var chapterIndex by mutableIntStateOf(0)
    var paragraphs by mutableStateOf<List<String>>(emptyList())
    var highlight by mutableStateOf<TtsHighlight?>(null)
    var loadingChapter by mutableStateOf(false)
    var trashRules by mutableStateOf<List<Trash>>(emptyList())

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
        val parsed = toParagraphs(chapterText, rules)
        paragraphs = parsed
        highlight = null
        active = true
        expanded = false
        playing = true
        if (parsed.isEmpty()) {
            loadChapterContent(targetBook, targetChapterIndex)
        }
    }

    /** Đồng bộ khi Reader tải xong nội dung chương hiện tại. */
    fun syncChapterTextIfMatching(
        targetBook: Properties,
        targetChapterIndex: Int,
        chapterText: String,
        rules: List<Trash>,
    ) {
        if (!active) return
        if (book?.url == targetBook.url && chapterIndex == targetChapterIndex && paragraphs.isEmpty() && chapterText.isNotBlank()) {
            trashRules = rules
            paragraphs = toParagraphs(chapterText, rules)
        }
    }

    /** Chuyển chương (từ nút >> / <<, Mục lục audio, hoặc tự động hết chương) — chạy kể cả ngoài Reader! */
    fun selectChapter(
        targetIdx: Int,
        syncLibrary: LibraryState? = null,
    ) {
        val currentBook = book ?: return
        val chapters = currentBook.chapList.orEmpty()
        if (targetIdx !in chapters.indices) return

        chapterIndex = targetIdx
        highlight = null
        paragraphs = emptyList()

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
                            text
                        }
                    if (book?.url == targetBook.url && chapterIndex == targetIdx) {
                        val rules = trashRules.ifEmpty { SettingsRepository.load().trash }
                        paragraphs = toParagraphs(raw, rules)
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
        loadJob?.cancel()
        PlatformTts.stop()
        active = false
        expanded = false
        playing = false
        highlight = null
    }
}
