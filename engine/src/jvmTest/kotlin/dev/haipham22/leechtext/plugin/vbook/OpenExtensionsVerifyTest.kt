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

    @Test
    fun repositoryJsonContainsAllThreeOpenExtensions() {
        val extDir =
            listOf(File("../../extensions"), File("../extensions"), File("extensions"))
                .map { it.canonicalFile }
                .firstOrNull { it.exists() } ?: return
        val repoFile = File(extDir, "repository.json")
        assertTrue(repoFile.exists(), "Missing $repoFile")
        val text = repoFile.readText()
        assertTrue(text.contains("khotruyenchu-open.zip"), "Missing khotruyenchu-open.zip")
        assertTrue(text.contains("lacatruyen-open.zip"), "Missing lacatruyen-open.zip")
        assertTrue(text.contains("sangtacviet-open.zip"), "Missing sangtacviet-open.zip")
    }

    @Test
    fun liveLaCaTruyenAndSangTacVietEndToEnd() {
        if (System.getenv("LIVE_OPEN_CHECK") != "1") return
        val log = platformEngineLogger()
        val extractor = PluginZipExtractor(log)
        val converter = VBookToLeechTextConverter()
        val extDir =
            listOf(File("../../extensions"), File("../extensions"), File("extensions"))
                .map { it.canonicalFile }
                .first { it.exists() }

        kotlinx.coroutines.runBlocking {
            // 1. La Cà Truyện (Open) v10 — test cả trường hợp user cũ còn lưu BASE_HOST=lacatruyen.email + URL cũ!
            val laca = converter.convert(extractor.extractFromZip(File(extDir, "lacatruyen-open.zip").absolutePath.toPath()))
            laca.config = (laca.config ?: mutableMapOf()).toMutableMap().apply { put("BASE_HOST", "https://lacatruyen.email") }
            val lacaBrowse = dev.haipham22.leechtext.plugin.js.loader.BrowseLoader.with(laca, log)
            val lacaTabs = lacaBrowse.menu("home")
            assertTrue(!lacaTabs.isNullOrEmpty(), "LaCa home tabs empty")
            val lacaGen = lacaBrowse.novels("gen", lacaTabs.first().input, "1")
            assertTrue(lacaGen != null && lacaGen.novels.isNotEmpty(), "LaCa gen empty")
            val lacaSearch = lacaBrowse.novels("search", "thanh", "1")
            assertTrue(lacaSearch != null && lacaSearch.novels.isNotEmpty(), "LaCa search('thanh') returned 0 results")
            val oldStoryUrl = "https://lacatruyen.email/story/xuyen-nhanh-phao-hoi-chuyen-tri-moi-loai-vo-liem-si"
            val lacaDetail = dev.haipham22.leechtext.plugin.js.loader.DetailLoader.with(laca, log).load(oldStoryUrl)
            assertNotNull(lacaDetail?.name, "LaCa detail null for old domain URL")
            val lacaToc = dev.haipham22.leechtext.plugin.js.loader.ListLoader.with(laca, log).load(oldStoryUrl)
            assertTrue(!lacaToc.isNullOrEmpty(), "LaCa toc empty for old domain URL")
            val lacaChap = dev.haipham22.leechtext.plugin.js.loader.TextLoader.with(laca, log).load(lacaToc.first().url!!)
            assertTrue(!lacaChap.isNullOrBlank() && lacaChap.length > 100, "LaCa chap empty/short")
            println("=== LACA LIVE OK: search=${lacaSearch.novels.size}, detail=${lacaDetail.name}, toc=${lacaToc.size}, chapLen=${lacaChap.length}")

            // 1b. Kho Truyện Chữ (Open)
            val ktc = converter.convert(extractor.extractFromZip(File(extDir, "khotruyenchu-open.zip").absolutePath.toPath()))
            val ktcBrowse = dev.haipham22.leechtext.plugin.js.loader.BrowseLoader.with(ktc, log)
            val ktcTabs = ktcBrowse.menu("home")
            assertTrue(!ktcTabs.isNullOrEmpty(), "KTC home tabs empty")
            val ktcGen = ktcBrowse.novels("gen", ktcTabs.first().input, "1")
            assertTrue(ktcGen != null && ktcGen.novels.isNotEmpty(), "KTC gen empty")
            val ktcUrl = ktcGen.novels.first().link!!
            val ktcDetail = dev.haipham22.leechtext.plugin.js.loader.DetailLoader.with(ktc, log).load(ktcUrl)
            assertNotNull(ktcDetail?.name, "KTC detail null")
            val ktcToc = dev.haipham22.leechtext.plugin.js.loader.ListLoader.with(ktc, log).load(ktcUrl)
            assertTrue(!ktcToc.isNullOrEmpty(), "KTC toc empty")
            println("=== KTC LIVE OK: gen=${ktcGen.novels.size}, detail=${ktcDetail.name}, toc=${ktcToc.size}")

            // 1c. TruyenVN (truyenvn.my) nếu có trong thư mục plugin local
            val userPluginDir = File(System.getProperty("user.home"), ".leechtext/tools/plugins")
            val truyenvnFile = File(userPluginDir, "467c360a-8100-c273-5920-dcb72f086e24.plugin")
            if (truyenvnFile.exists()) {
                val tvn = dev.haipham22.leechtext.util.LeechJson.decodeFromString<dev.haipham22.leechtext.entities.PluginEntity>(truyenvnFile.readText())
                val tvnBrowse = dev.haipham22.leechtext.plugin.js.loader.BrowseLoader.with(tvn, log)
                val tvnTabs = tvnBrowse.menu("home")
                assertTrue(!tvnTabs.isNullOrEmpty(), "TruyenVN home tabs empty")
                val tvnGen = tvnBrowse.novels("gen", tvnTabs.first().input, "1")
                assertTrue(tvnGen != null && tvnGen.novels.isNotEmpty(), "TruyenVN gen empty")
                val tvnUrl = tvnGen.novels.first().link!!
                val tvnDetail = dev.haipham22.leechtext.plugin.js.loader.DetailLoader.with(tvn, log).load(tvnUrl)
                assertNotNull(tvnDetail?.name, "TruyenVN detail null")
                val tvnToc = dev.haipham22.leechtext.plugin.js.loader.ListLoader.with(tvn, log).load(tvnUrl)
                assertTrue(!tvnToc.isNullOrEmpty(), "TruyenVN toc empty")
                val tvnChap = dev.haipham22.leechtext.plugin.js.loader.TextLoader.with(tvn, log).load(tvnToc.first().url!!)
                assertTrue(!tvnChap.isNullOrBlank(), "TruyenVN chap empty")
                println("=== TRUYENVN LIVE OK: gen=${tvnGen.novels.size}, detail=${tvnDetail.name}, toc=${tvnToc.size}, chapLen=${tvnChap.length}")
            }

            // 2. Sáng Tác Việt (Open) v8 — home, gen, search, detail, toc (including mirror fallback)
            val stv = converter.convert(extractor.extractFromZip(File(extDir, "sangtacviet-open.zip").absolutePath.toPath()))
            val stvBrowse = dev.haipham22.leechtext.plugin.js.loader.BrowseLoader.with(stv, log)
            val stvTabs = stvBrowse.menu("home")
            assertTrue(!stvTabs.isNullOrEmpty(), "STV home tabs empty")
            val stvGen = stvBrowse.novels("gen", stvTabs.first().input, "1")
            assertTrue(stvGen != null && stvGen.novels.isNotEmpty(), "STV gen empty")
            val stvSearch = stvBrowse.novels("search", "kiem", "1")
            assertTrue(stvSearch != null && stvSearch.novels.isNotEmpty(), "STV search('kiem') empty")
            val stvUrl = stvSearch.novels.first().link!!
            val stvDetail = dev.haipham22.leechtext.plugin.js.loader.DetailLoader.with(stv, log).load(stvUrl)
            assertNotNull(stvDetail?.name, "STV detail null")
            val stvToc = dev.haipham22.leechtext.plugin.js.loader.ListLoader.with(stv, log).load(stvUrl)
            assertTrue(!stvToc.isNullOrEmpty(), "STV toc empty")
            println("=== STV LIVE OK: gen=${stvGen.novels.size}, search=${stvSearch.novels.size}, detail=${stvDetail.name}, toc=${stvToc.size}")
        }
    }

    @Test
    fun vbookTtsPluginWithoutRegexpConvertsAndValidates() {
        val log = platformEngineLogger()
        val converter = VBookToLeechTextConverter()
        val persistence = dev.haipham22.leechtext.plugin.util.PluginPersistence(log)
        val chill =
            dev.haipham22.leechtext.plugin.vbook.model.VBookPluginEntity(
                name = "ChillAudio TTS",
                author = "B",
                version = 1,
                source = "https://chillaudio.org",
                regexp = null,
                description = "ChillAudio TTS plugin without regexp",
                locale = "vi_VN",
                type = "tts",
                scripts = mutableMapOf("tts" to "tts.js"),
                scriptContents = mutableMapOf("tts" to "function execute(text) { return Response.success(''); }"),
            )
        val entity = converter.convert(chill)
        assertEquals("^$", entity.regex)
        assertEquals("tts", entity.group)
        assertTrue(persistence.validate(entity), "TTS plugin without regexp must pass validation")
    }
}
