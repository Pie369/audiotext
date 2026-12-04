package dev.haipham22.leechtext.ui.reader

import androidx.compose.ui.text.font.FontFamily
import dev.haipham22.leechtext.util.EnginePaths
import okio.Path

/**
 * Font user tự drop vào ~/.leechtext/fonts/ (hoặc filesDir/fonts trên Android).
 * Key reader: "file:<tên-file>" — resolver map tại readerFontFamily.
 */
object UserFonts {
    val dir: Path get() = EnginePaths.dataDir / "fonts"
    private val cache = HashMap<String, FontFamily>()

    /** Danh sách file .ttf/.otf — tạo thư mục nếu chưa có. */
    fun list(): List<String> {
        val fs = okio.FileSystem.SYSTEM
        if (!fs.exists(dir)) fs.createDirectories(dir)
        return fs.list(dir).filter { it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true) }
            .map { it.name }
            .sorted()
    }

    /** Load và cache FontFamily cho file font người dùng (tránh đọc đĩa lặp lại khi recompose UI). */
    fun fontFamily(fileName: String): FontFamily? {
        cache[fileName]?.let { return it }
        return userFontFamily(fileName)?.also { cache[fileName] = it }
    }
}

/** Tiện ích dùng chung cho Theme.kt & ChapterReader.kt. */
fun cachedUserFontFamily(fileName: String): FontFamily? = UserFonts.fontFamily(fileName)

/** Mở thư mục font bằng file manager OS. */
expect fun openFontsFolder()

/** Load font từ file user — null nếu platform chưa hỗ trợ/file hỏng. */
expect fun userFontFamily(fileName: String): FontFamily?
