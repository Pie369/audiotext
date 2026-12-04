package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.plugin.BuiltInAiExtensions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BuiltInAiExtensionsTest {
    @Test
    fun `defaultExtensions seeds 6 translate and 5 ai extensions with unique uuids and required config specs`() {
        val list = BuiltInAiExtensions.defaultExtensions()
        assertEquals(11, list.size)

        val uuids = list.map { it.uuid }.toSet()
        assertEquals(11, uuids.size, "Every built-in AI extension must have a unique UUID")

        val translates = list.filter { it.group == "translate" }
        val assistants = list.filter { it.group == "ai" }
        assertEquals(6, translates.size)
        assertEquals(5, assistants.size)

        translates.forEach { ext ->
            val keys = ext.configSpec.orEmpty().keys
            assertTrue("API_KEY" in keys, "${ext.name} missing API_KEY")
            assertTrue("MODEL" in keys, "${ext.name} missing MODEL")
            assertTrue("GENRE" in keys, "${ext.name} missing GENRE")
            assertTrue("PROMPT" in keys, "${ext.name} missing PROMPT")
        }

        assistants.forEach { ext ->
            val keys = ext.configSpec.orEmpty().keys
            assertTrue("API_KEY" in keys, "${ext.name} missing API_KEY")
            assertTrue("MODEL" in keys, "${ext.name} missing MODEL")
            assertTrue("LEVEL" in keys, "${ext.name} missing LEVEL")
            assertTrue("SYSTEM_PROMPT" in keys, "${ext.name} missing SYSTEM_PROMPT")
        }
    }

    @Test
    fun `promptForGenre returns genre-specific prompt and appends custom instructions`() {
        val base = AiProviderService.promptForGenre("Tiên hiệp / Huyền huyễn", null)
        assertTrue(base.contains("tiên hiệp"))

        val withExtra = AiProviderService.promptForGenre("Đô thị / Hiện đại", "Giữ tên nhân vật tiếng Anh")
        assertTrue(withExtra.contains("đô thị"))
        assertTrue(withExtra.contains("Giữ tên nhân vật tiếng Anh"))

        val customOnly = AiProviderService.promptForGenre("Tùy chỉnh", "Chỉ dịch hội thoại")
        assertEquals("Chỉ dịch hội thoại", customOnly)
    }
}
