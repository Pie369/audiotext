package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.log.platformEngineLogger
import dev.haipham22.leechtext.plugin.js.api.HttpSpec
import dev.haipham22.leechtext.plugin.js.api.httpExecute
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Thông tin 1 giọng đọc AI TTS (ChillAudio / Google / OpenAI / Custom). */
data class AiTtsVoiceInfo(
    val id: String,
    val name: String,
    val lang: String,
    val provider: String,
    val requiresApiKey: Boolean = false,
)

/** Danh sách giọng đọc AI TTS tích hợp sẵn (ưu tiên giọng tiếng Việt tự nhiên). */
object AiTtsCatalog {
    const val CHILL_WS_URL =
        "wss://sami-normal-sg.capcutapi.com/internal/api/v1/ws" +
            "?device_id=7486429558272460289&iid=7486431924195657473&app_id=359289" +
            "&region=VN&update_version_code=5.7.1.2101&version_code=5.7.1" +
            "&appKey=ddjeqjLGMn&device_type=macos&device_platform=macos"

    const val CHILL_APP_KEY = "ddjeqjLGMn"

    const val CHILL_TOKEN =
        "WTV6R2t6V3ZwNUIwQkFETutGxuveRZ9iTmOBC/a3wzMS7zzza86Ky9nIfYhyeoSiWYP1ZO04X7X1+RThg/zczU6u8ga3dTIJpduvWpCqrmr0Kv7BJf6tcGFgevJ/Jaa1slHj/l4NUJ/eCesl1dYBYQ51oKbuFnZjF7qXVWzsoz326XwRdNEmOufSHnuW+kuy+sS7K/sn3gVWsCC4XFi+FYntDxrVTYS/Pv2LtBgpgULmib5+5kMq2ZuJfCDYvq4NthciciB6KUCf1sOsu7VD/27Tquz8Q58NYALFvX85bjvxQJOz0iV3oUiip0RyqR1ltZPNI/LgN2OGCphyCgOJdlUUdgIbSJpaKL+5PMTM4yBuwCU4QPbYYzTs9x2ZA+7zt41ng+i5+EPtePyDjR4VFTz+7zglLw/E+KqN/nscyqLCyrumn4YgfQ3JYnSnz1WLE6q3aD175yweKBj9f9jyqxnLVmEYy9VjmoxuYNRgVmfT6M17bT9iL0PJTlJ6UqKHuNRT6ubv37ZSr961Gw+RJhyLUDBt8AD1B8YDdF4OImS+LgGjfujaY1agc4tfrnk4V4YcAXyTRlYwLMC9ATDp9CbiBrlMBmYm88gwGaTR9pbI2KcQ4Kg86jZYc6CxNM34sbMG/1LlmqvqLe+E3IG6ebOmyVbL+kYK70c1fT5TcmzVwX5O3JGkHHtFoeCmd4Eyyov6QsO1Jewx0gpjp05dqw=="

    val VOICES: List<AiTtsVoiceInfo> =
        listOf(
            AiTtsVoiceInfo("chillaudio:BV421_vivn_streaming", "ChillAudio · Nữ nhẹ nhàng", "vi-VN", "ChillAudio"),
            AiTtsVoiceInfo("chillaudio:vi_female_huong", "ChillAudio · Nữ trầm ấm", "vi-VN", "ChillAudio"),
            AiTtsVoiceInfo("chillaudio:BV074_streaming", "ChillAudio · Nữ cá tính", "vi-VN", "ChillAudio"),
            AiTtsVoiceInfo("chillaudio:BV075_streaming", "ChillAudio · Nam ấm áp", "vi-VN", "ChillAudio"),
            AiTtsVoiceInfo("google:vi", "Google TTS · Tiếng Việt", "vi-VN", "Google"),
            AiTtsVoiceInfo("openai:nova", "OpenAI AI · Nova (Nữ)", "vi-VN", "OpenAI", requiresApiKey = true),
            AiTtsVoiceInfo("openai:alloy", "OpenAI AI · Alloy (Trung tính)", "vi-VN", "OpenAI", requiresApiKey = true),
            AiTtsVoiceInfo("openai:onyx", "OpenAI AI · Onyx (Nam trầm)", "vi-VN", "OpenAI", requiresApiKey = true),
            AiTtsVoiceInfo("openai:shimmer", "OpenAI AI · Shimmer (Nữ nhẹ)", "vi-VN", "OpenAI", requiresApiKey = true),
            AiTtsVoiceInfo("openai:echo", "OpenAI AI · Echo (Nam)", "vi-VN", "OpenAI", requiresApiKey = true),
        )
}

/** Tổng hợp văn bản thành MP3 bytes bằng nền tảng AI TTS (ChillAudio / Google / OpenAI). */
object AiTtsSynthesizer {
    fun buildChillAudioRequestJson(
        text: String,
        speaker: String,
    ): String {
        val innerPayload =
            buildJsonObject {
                put(
                    "audio_config",
                    buildJsonObject {
                        put("bit_rate", 128000)
                        put("format", "mp3")
                        put("sample_rate", 24000)
                    },
                )
                put("speaker", speaker)
                put("text", text.trim())
            }.toString()
        return buildJsonObject {
            put("appkey", AiTtsCatalog.CHILL_APP_KEY)
            put("event", "StartTask")
            put("namespace", "TTS")
            put("payload", innerPayload)
            put("token", AiTtsCatalog.CHILL_TOKEN)
            put("version", "sdk_v1")
        }.toString()
    }

    /** Chia đoạn dài thành các câu ≤ [maxLen] ký tự (giữ nguyên ngữ điệu dấu câu). */
    fun splitChunks(
        text: String,
        maxLen: Int,
    ): List<String> {
        val result = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.length > maxLen) {
            val slice = remaining.substring(0, maxLen)
            val breakIdx =
                slice.lastIndexOfAny(charArrayOf('.', '!', '?', ';', '\n', ','))
                    .takeIf { it > 20 }
                    ?: slice.lastIndexOf(' ').takeIf { it > 20 }
                    ?: maxLen
            val part = remaining.substring(0, (breakIdx + 1).coerceAtMost(remaining.length)).trim()
            if (part.isNotEmpty()) result.add(part)
            remaining = remaining.substring((breakIdx + 1).coerceAtMost(remaining.length)).trim()
        }
        if (remaining.isNotEmpty()) result.add(remaining)
        return result
    }

    /** Tổng hợp MP3 cho [voiceId] (chillaudio:* | google:* | openai:*). */
    fun synthesizeMp3(
        text: String,
        voiceId: String,
        rate: Float = 1.0f,
        apiUrl: String = "https://api.openai.com/v1/audio/speech",
        apiKey: String = "",
    ): ByteArray {
        val provider = voiceId.substringBefore(':')
        val voice = voiceId.substringAfter(':', "")
        return when (provider) {
            "chillaudio" -> {
                val speaker = voice.ifBlank { "BV421_vivn_streaming" }
                val chunks = splitChunks(text, 280)
                concatBytes(chunks.map { synthesizeChillAudioMp3(it, speaker) })
            }

            "google" -> {
                val lang = voice.ifBlank { "vi" }
                val chunks = splitChunks(text, 180)
                concatBytes(chunks.map { synthesizeGoogleMp3(it, lang) })
            }

            "openai" -> {
                require(apiKey.isNotBlank()) { "Cần nhập API Key trong Cài đặt → Đọc truyện để dùng OpenAI/Custom AI TTS" }
                val chunks = splitChunks(text, 1000)
                concatBytes(chunks.map { synthesizeOpenAiMp3(it, voice.ifBlank { "nova" }, apiUrl, apiKey, rate) })
            }

            else -> error("Nhà cung cấp TTS không hợp lệ: $voiceId")
        }
    }

    private fun synthesizeGoogleMp3(
        text: String,
        lang: String,
    ): ByteArray {
        val encoded = encodeUrlParam(text)
        val url = "https://translate.google.com/translate_tts?ie=UTF-8&tl=$lang&client=tw-ob&q=$encoded"
        val res =
            httpExecute(
                HttpSpec(
                    method = "GET",
                    url = url,
                    headers = mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"),
                ),
                platformEngineLogger(),
            )
        require(res.code in 200..299 && res.body.isNotEmpty()) { "Google TTS lỗi HTTP ${res.code}" }
        return res.body
    }

    private fun synthesizeOpenAiMp3(
        text: String,
        voice: String,
        apiUrl: String,
        apiKey: String,
        rate: Float,
    ): ByteArray {
        val bodyJson =
            buildJsonObject {
                put("model", "tts-1")
                put("input", text)
                put("voice", voice)
                put("response_format", "mp3")
                put("speed", rate.coerceIn(0.25f, 4.0f))
            }.toString()
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = apiUrl.ifBlank { "https://api.openai.com/v1/audio/speech" },
                    headers =
                    mapOf(
                        "Authorization" to "Bearer ${apiKey.trim()}",
                        "Content-Type" to "application/json",
                    ),
                    body = bodyJson.encodeToByteArray(),
                    bodyContentType = "application/json",
                ),
                platformEngineLogger(),
            )
        require(res.code in 200..299 && res.body.isNotEmpty()) { "AI TTS API lỗi HTTP ${res.code}" }
        return res.body
    }

    private fun concatBytes(parts: List<ByteArray>): ByteArray {
        if (parts.size == 1) return parts[0]
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var offset = 0
        for (p in parts) {
            p.copyInto(out, offset)
            offset += p.size
        }
        return out
    }

    private fun encodeUrlParam(s: String): String {
        val bytes = s.encodeToByteArray()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) || c == '-'.code || c == '_'.code || c == '.'.code) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                sb.append(HEX[c shr 4])
                sb.append(HEX[c and 0x0F])
            }
        }
        return sb.toString()
    }

    private const val HEX = "0123456789ABCDEF"
}

/** Platform WebSocket actual cho ChillAudio / CapCut SAMI TTS (OkHttp trên JVM, URLSession trên Apple). */
internal expect fun synthesizeChillAudioMp3(
    text: String,
    speaker: String,
): ByteArray
