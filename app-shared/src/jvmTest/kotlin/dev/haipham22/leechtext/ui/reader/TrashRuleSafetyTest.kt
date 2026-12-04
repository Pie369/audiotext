package dev.haipham22.leechtext.ui.reader

import dev.haipham22.leechtext.models.Trash
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrashRuleSafetyTest {
    @Test
    fun invalidRegexTrashRuleDoesNotCrashAndFallsBackToLiteralReplace() {
        val badRule =
            Trash().apply {
                src = "[Quảng cáo (chưa đóng ngoặc"
                to = ""
                replace = true
            }
        val raw = "<p>Đoạn mở đầu [Quảng cáo (chưa đóng ngoặc hết.</p><p>Đoạn thứ hai bình thường.</p>"
        val paragraphs = toParagraphs(raw, listOf(badRule))
        assertEquals(2, paragraphs.size)
        assertFalse(paragraphs[0].contains("[Quảng cáo"))
        assertTrue(paragraphs[0].contains("Đoạn mở đầu"))
    }

    @Test
    fun jsRegexSlashesAreStrippedAndValidated() {
        assertEquals("(?i)quảng cáo", normalizeTrashRegexPattern("/quảng cáo/i"))
        assertEquals("spam\\d+", normalizeTrashRegexPattern("/spam\\d+/"))
        assertNull(validateTrashRegexPattern("/quảng cáo/i"))
        assertNotNull(validateTrashRegexPattern("[unclosed("))
    }

    @Test
    fun sanitizeTextForTtsSkipsSymbolOnlyParagraphsAndCleansRealSentences() {
        // Bước 1: Chỉ có ký tự đặc biệt / dấu câu / ký tự ẩn → trả null để skip!
        assertNull(sanitizeTextForTts("!?"))
        assertNull(sanitizeTextForTts("......"))
        assertNull(sanitizeTextForTts("***"))
        assertNull(sanitizeTextForTts("---"))
        assertNull(sanitizeTextForTts("\"\"  \u200B\uFEFF\u00A0"))

        // Bước 2: Câu có chữ/số → rút gọn dấu chấm lửng, gom !?, bỏ ngoặc kép trơ trọi cho ChillAudio
        val cleaned1 = sanitizeTextForTts("\"Đương nhiên là giữa ngươi...\"", isChillAudio = true)
        assertEquals("Đương nhiên là giữa ngươi.", cleaned1)

        val cleaned2 = sanitizeTextForTts("Chuyện này...... là sao!?", isChillAudio = true)
        assertEquals("Chuyện này, là sao?", cleaned2)

        // buildTtsSegments bỏ qua đoạn "!?" nhưng giữ nguyên chỉ số paragraphIndex để highlight khớp UI!
        val uiParagraphs = listOf("Đoạn một.", "!?", "......", "Đoạn hai có chữ.")
        val segments = buildTtsSegments(uiParagraphs, maxChars = 200)
        assertEquals(2, segments.size)
        assertEquals(0, segments[0].paragraphIndex)
        assertEquals(3, segments[1].paragraphIndex)
    }
}
