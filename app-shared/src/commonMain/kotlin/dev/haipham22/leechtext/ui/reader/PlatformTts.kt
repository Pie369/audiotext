package dev.haipham22.leechtext.ui.reader

/** Thông tin giọng đọc TTS của hệ thống (Windows SAPI / iOS AVSpeechSynthesizer). */
data class TtsVoice(
    val id: String,
    val name: String,
    val lang: String,
)

/**
 * Text-to-Speech đa nền tảng (Windows 11 + iOS).
 * Đọc từng đoạn văn bản bất đồng bộ; gọi [onDone] khi đọc xong (không gọi nếu bị [stop]).
 */
expect object PlatformTts {
    /** Danh sách giọng đọc có sẵn trên máy (ưu tiên tiếng Việt lên đầu). */
    fun listVoices(): List<TtsVoice>

    /** Đọc đoạn [text] với tốc độ [rate] (0.5f..2.0f, mặc định 1.0f) và giọng [voiceId]. */
    fun speak(
        text: String,
        rate: Float = 1.0f,
        voiceId: String? = null,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    )

    /** Dừng đọc ngay lập tức. */
    fun stop()
}
