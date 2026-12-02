package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.log.platformEngineLogger
import dev.haipham22.leechtext.util.EnginePaths
import dev.haipham22.leechtext.util.SettingsRepository
import okio.FileSystem
import okio.Path.Companion.toPath
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupServiceTest {
    @Test
    fun exportAndImportBackupRoundTrip() {
        val log = platformEngineLogger()
        val tmpRoot = Files.createTempDirectory("leechtext-backup-test").toFile()
        val prevDir = EnginePaths.dataDir
        try {
            val srcData = File(tmpRoot, "src").apply { mkdirs() }
            EnginePaths.init(srcData.absolutePath.toPath())
            SettingsRepository.save(SettingsRepository.defaults().copy(workPath = srcData.absolutePath))

            // Tạo 1 plugin giả + 1 sách giả + lịch sử đọc trong EnginePaths.dataDir
            val srcDataDir = File(srcData, ".leechtext").apply { mkdirs() }
            val pluginsDir = File(srcDataDir, "tools/plugins").apply { mkdirs() }
            File(pluginsDir, "test-plugin.plugin").writeText("""{"uuid":"test-plugin","name":"Test"}""")
            val bookDir = File(srcData, "output/book1").apply { mkdirs() }
            File(bookDir, "properties.json").writeText("""{"name":"Truyen Test","url":"https://example.com/1"}""")
            File(bookDir, "lastread.txt").writeText("5")

            val backupZip = File(tmpRoot, "backup.zip").absolutePath.toPath()
            val exported = BackupService.exportBackup(backupZip, includeChapters = false, log = log)
            assertEquals(1, exported.books)
            assertEquals(1, exported.plugins)
            assertTrue(FileSystem.SYSTEM.exists(backupZip))

            // Khôi phục sang thư mục mới hoàn toàn (giả lập chuyển máy Windows <-> iOS)
            val dstData = File(tmpRoot, "dst").apply { mkdirs() }
            EnginePaths.init(dstData.absolutePath.toPath())
            SettingsRepository.save(SettingsRepository.defaults().copy(workPath = dstData.absolutePath))

            val imported = BackupService.importBackup(backupZip, log = log)
            assertEquals(1, imported.books)
            assertEquals(1, imported.plugins)
            assertTrue(File(dstData, ".leechtext/tools/plugins/test-plugin.plugin").exists())
            assertTrue(File(dstData, "output/book1/properties.json").exists())
            assertEquals("5", File(dstData, "output/book1/lastread.txt").readText())
        } finally {
            EnginePaths.init(prevDir)
            tmpRoot.deleteRecursively()
        }
    }
}
