package dev.haipham22.leechtext.plugin.vbook

import dev.haipham22.leechtext.log.platformEngineLogger
import dev.haipham22.leechtext.plugin.PluginManager
import okio.Path.Companion.toPath
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OpenExtensionsVerifyTest {
    @Test
    fun allThreeOpenExtensionsExtractConvertAndSupportDomainOverride() {
        val log = platformEngineLogger()
        val extractor = PluginZipExtractor(log)
        val converter = VBookToLeechTextConverter()
        val extDir =
            listOf(File("../../extensions"), File("../extensions"), File("extensions"))
                .map { it.canonicalFile }
                .firstOrNull { it.exists() } ?: return
        val zips = listOf("khotruyenchu-open.zip", "lacatruyen-open.zip", "sangtacviet-open.zip")

        val pm = PluginManager(log)
        for (name in zips) {
            val zipFile = File(extDir, name)
            assertTrue(zipFile.exists(), "Missing $zipFile")
            val vbook = extractor.extractFromZip(zipFile.absolutePath.toPath())
            assertTrue(vbook.config.containsKey("BASE_HOST"), "$name must declare BASE_HOST config")
            val entity = converter.convert(vbook)
            assertNotNull(entity.configSpec?.get("BASE_HOST"), "$name configSpec missing BASE_HOST")
            pm.add(entity)
        }

        // Verify default URL matching
        assertEquals("Kho Truyện Chữ (Open)", pm.get("https://khotruyenchu.fun/truyen/test/")?.name)
        assertEquals("La Cà Truyện (Open)", pm.get("https://lacatruyen.email/story/test")?.name)
        assertEquals("Sáng Tác Việt (Open)", pm.get("https://sangtacviet.com/truyen/dich/1/54656/")?.name)

        // Verify domain override matching khi site đổi sang tên miền hoàn toàn mới
        val ktc = pm.get("https://khotruyenchu.fun/truyen/test/")!!
        ktc.source = "https://khotruyenmoi.xyz"
        assertEquals("Kho Truyện Chữ (Open)", pm.get("https://khotruyenmoi.xyz/truyen/test/")?.name)
    }
}
