package dev.haipham22.leechtext.action

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiTtsSynthesizerTest {
    @Test
    fun splitChunksPreservesAllTextWithoutDroppingWords() {
        val sample =
            "Khóe miệng Ân Phượng Trì hơi nhếch lên, nụ cười đó ẩn chứa một tia lạnh lẽo. " +
                "Danh sách đã công bố kia, những kẻ ngoài mặt đó, chẳng qua chỉ là những đệ tử bình thường " +
                "được chọn từ các đạo thống ra để điểm danh cho đủ số, tinh anh thực sự đã được điều động đi từ lâu rồi."
        val chunks = AiTtsSynthesizer.splitChunks(sample, 100)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 105 })
        // Đảm bảo không bị mất bất kỳ từ nào khi chia đoạn
        assertEquals(sample.replace(Regex("\\s+"), " ").trim(), chunks.joinToString(" ").replace(Regex("\\s+"), " ").trim())
    }

    @Test
    fun chillAudioRequestJsonContainsSpeakerAndMp3Format() {
        val json = AiTtsSynthesizer.buildChillAudioRequestJson("Xin chào Audiotext", "BV421_vivn_streaming")
        assertTrue(json.contains("BV421_vivn_streaming"))
        assertTrue(json.contains("mp3"))
        assertTrue(json.contains("StartTask"))
    }
}
