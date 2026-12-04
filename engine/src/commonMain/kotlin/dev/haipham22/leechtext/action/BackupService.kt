package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.security.ZipSecurityValidator
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.SettingsRepository
import dev.haipham22.leechtext.util.ZipIo
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** Thống kê sau khi sao lưu / khôi phục. */
data class BackupStats(
    val books: Int,
    val plugins: Int,
    val files: Int,
)

/**
 * Sao lưu & khôi phục dữ liệu LeechText (tủ sách, lịch sử đọc, bookmark, plugin, cài đặt)
 * thành file .zip — KMP common (chạy trên cả Windows và iOS qua ZipIo + okio).
 */
object BackupService {
    private val fs: FileSystem get() = FileSystem.SYSTEM

    /**
     * Xuất toàn bộ dữ liệu sang file [destZip].
     * @param includeChapters true = kèm toàn bộ nội dung chương đã tải (raw/); false = chỉ metadata + lịch sử + plugin + cài đặt.
     */
    fun exportBackup(
        destZip: Path,
        includeChapters: Boolean,
        log: EngineLogger,
    ): BackupStats {
        val dataDir = EnginePaths.dataDir
        val workDir = SettingsRepository.load().workPath.takeIf { it.isNotBlank() }?.toPath() ?: dataDir
        val tmpZip = destZip.parent?.resolve(destZip.name + ".tmp") ?: (dataDir / "backup.zip.tmp")
        runCatching { if (fs.exists(tmpZip)) fs.delete(tmpZip) }
        tmpZip.parent?.let { fs.createDirectories(it) }

        var files = 0
        var plugins = 0
        var books = 0

        try {
            // 1. Settings & repositories
            val toolsDir = dataDir / "tools"
            listOf("setting.json", "repository.json").forEach { name ->
                val f = toolsDir / name
                if (fs.exists(f)) {
                    ZipIo.addFile(tmpZip, f, rootFolder = "tools", log = log)
                    files++
                }
            }

            // 2. Installed plugins (.plugin)
            val pluginsDir = toolsDir / "plugins"
            if (fs.exists(pluginsDir)) {
                fs.list(pluginsDir).filter { it.name.endsWith(".plugin") }.forEach { pf ->
                    ZipIo.addFile(tmpZip, pf, rootFolder = "tools/plugins", log = log)
                    plugins++
                    files++
                }
            }

            // 3. Books in output/
            val outputDir = workDir / "output"
            if (fs.exists(outputDir)) {
                fs.list(outputDir).forEach { bookDir ->
                    if (fs.metadataOrNull(bookDir)?.isDirectory != true) return@forEach
                    val props = bookDir / "properties.json"
                    if (!fs.exists(props)) return@forEach
                    books++
                    val relBook = "output/${bookDir.name}"
                    listOf("properties.json", "lastread.txt", "bookmarks.json").forEach { name ->
                        val f = bookDir / name
                        if (fs.exists(f)) {
                            ZipIo.addFile(tmpZip, f, rootFolder = relBook, log = log)
                            files++
                        }
                    }
                    // Bìa sách (cover.jpg/png/webp)
                    val bookDataDir = bookDir / "data"
                    if (fs.exists(bookDataDir)) {
                        fs.list(bookDataDir).filter { it.name.startsWith("cover.") }.forEach { cf ->
                            ZipIo.addFile(tmpZip, cf, rootFolder = "$relBook/data", log = log)
                            files++
                        }
                    }
                    // Nội dung chương đã tải (tùy chọn)
                    if (includeChapters) {
                        val rawDir = bookDir / "raw"
                        if (fs.exists(rawDir)) {
                            ZipIo.addFolder(tmpZip, rawDir, rootFolder = relBook, log = log)
                            files += runCatching { fs.list(rawDir).size }.getOrDefault(0)
                        }
                    }
                }
            }

            if (files == 0) {
                error("Không có dữ liệu để sao lưu")
            }

            destZip.parent?.let { fs.createDirectories(it) }
            runCatching { if (fs.exists(destZip)) fs.delete(destZip) }
            fs.atomicMove(tmpZip, destZip)
            log.add("[Backup] Exported $books books, $plugins plugins, $files files -> $destZip")
            return BackupStats(books = books, plugins = plugins, files = files)
        } catch (e: Exception) {
            runCatching { if (fs.exists(tmpZip)) fs.delete(tmpZip) }
            throw e
        }
    }

    /**
     * Khôi phục dữ liệu từ file [srcZip] — kiểm tra bảo mật ZIP Slip/Bomb trước khi giải nén.
     * Chỉ cho phép giải nén entry thuộc `tools/` hoặc `output/`.
     */
    fun importBackup(
        srcZip: Path,
        log: EngineLogger,
    ): BackupStats {
        require(fs.exists(srcZip)) { "File sao lưu không tồn tại: $srcZip" }
        // Validate ZIP security (chống zip bomb / path traversal)
        ZipSecurityValidator.validateZipFile(srcZip, log)

        val dataDir = EnginePaths.dataDir
        val prevSettings = SettingsRepository.load()
        val workDir = prevSettings.workPath.takeIf { it.isNotBlank() }?.toPath() ?: dataDir
        val entries = ZipIo.entries(srcZip, log)
        require(entries.isNotEmpty()) { "File sao lưu trống hoặc không hợp lệ" }

        var files = 0
        val bookDirs = HashSet<String>()
        var plugins = 0

        for (entry in entries) {
            if (entry.isDirectory) continue
            val name = entry.name.replace('\\', '/').trimStart('/')
            ZipSecurityValidator.validateEntryName(name)

            val target: Path =
                when {
                    name.startsWith("tools/") -> dataDir / name
                    name.startsWith("output/") -> workDir / name
                    else -> continue // Strict allowlist: bỏ qua mọi file ngoài tools/ và output/
                }

            val bytes = ZipIo.readEntry(srcZip, entry.name, log) ?: continue
            target.parent?.let { fs.createDirectories(it) }
            fs.write(target) { write(bytes) }
            files++

            if (name.startsWith("tools/plugins/") && name.endsWith(".plugin")) {
                plugins++
            } else if (name.startsWith("output/") && name.endsWith("/properties.json")) {
                bookDirs.add(name.substringBefore("/properties.json"))
            }
        }

        // Cập nhật savePath trong properties.json nếu đường dẫn workDir khác máy cũ (vd Windows <-> iOS)
        val outputDir = workDir / "output"
        for (rel in bookDirs) {
            val folderName = rel.removePrefix("output/")
            val bookDir = outputDir / folderName
            val propsPath = bookDir / "properties.json"
            val props = loadHistory(propsPath.toString(), log)
            if (props != null && props.savePath != bookDir.toString()) {
                props.savePath = bookDir.toString()
                saveHistory(props, log)
            }
        }

        // Giữ nguyên phiên OAuth Google cục bộ của thiết bị hiện tại (không để bản sao lưu PC đè token/Client ID sang iOS gây lỗi 401!)
        runCatching {
            val imported = SettingsRepository.load()
            SettingsRepository.save(
                imported.copy(
                    googleClientId = prevSettings.googleClientId,
                    googleClientSecret = prevSettings.googleClientSecret,
                    googleAccessToken = prevSettings.googleAccessToken,
                    googleRefreshToken = prevSettings.googleRefreshToken,
                    googleTokenExpiry = prevSettings.googleTokenExpiry,
                    googleUserEmail = prevSettings.googleUserEmail,
                ),
            )
        }

        log.add("[Backup] Imported ${bookDirs.size} books, $plugins plugins, $files files <- $srcZip")
        return BackupStats(books = bookDirs.size, plugins = plugins, files = files)
    }
}
