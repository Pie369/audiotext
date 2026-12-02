package dev.haipham22.leechtext.plugin.js.api

import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.log.platformEngineLogger
import dev.haipham22.leechtext.plugin.js.loader.LoaderType
import dev.haipham22.leechtext.plugin.js.loader.TextLoader
import dev.haipham22.leechtext.plugin.js.sandbox.createSandbox
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Browser API + Rhino instance binding regression tests (Engine.newBrowser, Html.clean, TextLoader.lastError). */
class BrowserDesktopOnlyTest {
    @Test
    fun newBrowserReturnsInstance() {
        val browser = Engine.newBrowser()
        assertNotNull(browser, "Engine.newBrowser() phải trả Browser instance")
    }

    @Test
    fun rhinoSandboxCanCallEngineNewBrowserAndHtmlClean() {
        val log = platformEngineLogger()
        val sandbox =
            createSandbox(log) {
                loaderType = LoaderType.TEXT
                baseUrl = "https://example.com"
            }
        try {
            val ok =
                sandbox.execute(
                    """
                    function checkApis() {
                        var b = Engine.newBrowser();
                        var cleaned = Html.clean("<div><p>Hello</p><script>bad()</script></div>", ["script"]);
                        return {
                            hasBrowser: !!b,
                            hasLaunchVisible: typeof b.launchVisible === "function",
                            cleaned: String(cleaned)
                        };
                    }
                    """.trimIndent(),
                    "api-check.js",
                )
            assertTrue(ok, "Script must execute without error")
            val result = sandbox.callFunction("checkApis") as? Map<*, *>
            assertNotNull(result, "checkApis() must return a map")
            assertEquals(true, result["hasBrowser"], "Engine.newBrowser() must work on Rhino instance")
            assertEquals(true, result["hasLaunchVisible"], "Browser.launchVisible() must be exposed")
            val cleaned = result["cleaned"]?.toString().orEmpty()
            assertTrue(cleaned.contains("Hello") && !cleaned.contains("bad()"), "Html.clean must strip script tags: $cleaned")
        } finally {
            sandbox.close()
        }
    }

    @Test
    fun textLoaderCapturesResponseErrorInLastError() = runBlocking {
        val plugin =
            PluginEntity(
                name = "ErrTest",
                source = "https://example.com",
                chapGetter = """function execute(url) { return Response.error("Yêu cầu xác thực CAPTCHA"); }""",
            )
        val loader = TextLoader.with(plugin, platformEngineLogger())
        val text = loader.load("https://example.com/ch1")
        assertEquals("", text)
        assertEquals("Yêu cầu xác thực CAPTCHA", loader.lastError)
    }
}
