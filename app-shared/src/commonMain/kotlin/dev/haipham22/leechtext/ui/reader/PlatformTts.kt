package dev.haipham22.leechtext.ui.reader

/** Thông tin giọng đọc TTS của hệ thống / AI (ChillAudio / Google / OpenAI / SAPI / AVSpeech). */
data class TtsVoice(
    val id: String,
    val name: String,
    val lang: String,
)

/**
 * Text-to-Speech đa nền tảng (Windows 11 + iOS).
 * Hỗ trợ pre-fetch đoạn tiếp theo để đọc liên tục không bị ngắt quãng, tốc độ 0.5x–4.0x.
 */
expect object PlatformTts {
    /** Danh sách giọng đọc có sẵn (AI TTS tiếng Việt ưu tiên lên đầu). */
    fun listVoices(): List<TtsVoice>

    /** Tổng hợp trước âm thanh của đoạn kế tiếp vào cache RAM (không phát) để chuyển đoạn mượt 0ms. */
    fun prefetch(
        text: String,
        rate: Float = 1.0f,
        voiceId: String? = null,
    )

    /** Đọc đoạn [text] với tốc độ [rate] (0.5f..4.0f), độ cao [pitch] (0.5f..3.0f) và giọng [voiceId]. */
    fun speak(
        text: String,
        rate: Float = 1.0f,
        voiceId: String? = null,
        pitch: Float = 1.0f,
        onDone: () -> Unit,
        onError: (String) -> Unit,
    )

    /** Dừng đọc ngay lập tức. */
    fun stop()

    /** Cập nhật thông tin Now Playing (Màn hình khóa / Control Center iOS) & gán phím điều khiển tai nghe/nền. */
    fun updateNowPlaying(
        title: String,
        subtitle: String,
        playing: Boolean,
        rate: Float,
        onPlay: () -> Unit,
        onPause: () -> Unit,
        onNext: () -> Unit,
        onPrev: () -> Unit,
    )

    /** Xóa thông tin Now Playing khi đóng trình phát Audio. */
    fun clearNowPlaying()
}
