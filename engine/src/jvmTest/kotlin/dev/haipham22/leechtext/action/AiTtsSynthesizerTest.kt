package dev.haipham22.leechtext.action

import kotlin.test.Test
import kotlin.test.assertTrue

class AiTtsSynthesizerTest {
    @Test
    fun chillAudioSynthesizesRealVietnameseMp3() {
        val mp3 =
            AiTtsSynthesizer.synthesizeMp3(
                text = "Xin chào, đây là giọng đọc truyện AI tiếng Việt.",
                voiceId = "chillaudio:BV421_vivn_streaming",
            )
        assertTrue(mp3.size > 1000, "ChillAudio phải trả về dữ liệu MP3 hợp lệ, nhận ${mp3.size} bytes")
    }
}
