package dev.haipham22.leechtext.action

import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.HttpSpec
import dev.haipham22.leechtext.plugin.js.api.httpExecute
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Dịch vụ gọi API AI đa nền tảng (KMP common: Windows & iOS qua [httpExecute])
 * cho cả nhóm extension **DỊCH** (AI Translate) và **AI** (Trợ lý đọc truyện) kiểu vBook:
 * Gemini, ChatGPT (OpenAI), Claude (Anthropic), DeepSeek, Grok (xAI), DeepL.
 */
object AiProviderService {
    private val json = Json { ignoreUnknownKeys = true }

    /** Danh sách thể loại truyện + prompt dịch chuẩn văn phong Việt. */
    val GENRE_OPTIONS: List<Pair<String, String>> =
        listOf(
            "Tiên hiệp / Huyền huyễn" to
                "Dịch đoạn truyện tiên hiệp/huyền huyễn sau sang tiếng Việt mượt mà, giữ đúng tên riêng Hán-Việt, cảnh giới tu luyện, công pháp, pháp bảo và cách xưng hô cổ trang (đạo hữu, tiền bối, tại hạ, bản tọa). Chỉ trả về bản dịch, không giải thích thêm.",
            "Kiếm hiệp / Cổ đại" to
                "Dịch đoạn truyện kiếm hiệp/cổ đại sau sang tiếng Việt tự nhiên, giữ đúng chiêu thức võ học, môn phái, chức tước và văn phong cổ trang giàu hình ảnh. Chỉ trả về bản dịch, không bình luận.",
            "Đô thị / Hiện đại" to
                "Dịch đoạn truyện đô thị/hiện đại sau sang tiếng Việt tự nhiên như văn phong đời thường, hội thoại sắc sảo, dễ đọc, tránh dịch word-by-word kiểu convert. Chỉ trả về bản dịch.",
            "Khoa huyễn / Hệ thống" to
                "Dịch đoạn truyện khoa huyễn/hệ thống sau sang tiếng Việt rõ ràng, nhất quán thuật ngữ kỹ năng, bảng thông số hệ thống và tên trang bị. Chỉ trả về bản dịch.",
            "Ngôn tình / Lãng mạn" to
                "Dịch đoạn truyện ngôn tình sau sang tiếng Việt mềm mại, giàu cảm xúc, xưng hô tinh tế phù hợp bối cảnh nhân vật. Chỉ trả về bản dịch.",
            "Tùy chỉnh" to
                "Dịch đoạn truyện sau sang tiếng Việt tự nhiên, mượt mà, giữ đúng mạch văn và cảm xúc của bản gốc. Chỉ trả về bản dịch.",
        )

    fun promptForGenre(
        genre: String?,
        customPrompt: String?,
    ): String {
        val custom = customPrompt?.trim().orEmpty()
        if (custom.isNotEmpty() && genre == "Tùy chỉnh") return custom
        val base = GENRE_OPTIONS.firstOrNull { it.first == genre }?.second ?: GENRE_OPTIONS.first().second
        return if (custom.isNotEmpty()) "$base\nYêu cầu bổ sung: $custom" else base
    }

    /** Dịch toàn bộ nội dung chương bằng extension nhóm `translate` (tự chia chunk ~3500 ký tự). */
    fun translateChapter(
        plugin: PluginEntity,
        chapterText: String,
        log: EngineLogger,
        genreOverride: String? = null,
        promptOverride: String? = null,
    ): String {
        val clean = chapterText.trim()
        if (clean.isEmpty()) error("Nội dung chương trống")
        val cfg = plugin.config ?: emptyMap()
        val provider = detectProvider(plugin)
        val apiKey = cfg["API_KEY"]?.trim().orEmpty()
        if (apiKey.isBlank()) error("Chưa nhập API Key trong Cài đặt nguồn của ${plugin.name}")

        val model = cfg["MODEL"]?.trim().orEmpty().ifBlank { defaultModelFor(provider) }
        val genre = genreOverride?.takeIf { it.isNotBlank() } ?: cfg["GENRE"].orEmpty()
        val systemPrompt = promptForGenre(genre, promptOverride ?: cfg["PROMPT"])
        val temp = cfg["TEMPERATURE"]?.toDoubleOrNull()?.coerceIn(0.0, 1.5) ?: 0.3

        val chunks = splitIntoChunks(clean, maxChars = 3400)
        val translatedParts = ArrayList<String>(chunks.size)
        for (chunk in chunks) {
            val out =
                if (provider == "deepl") {
                    callDeepL(apiKey, model, chunk, log)
                } else {
                    callLlm(
                        provider = provider,
                        apiKey = apiKey,
                        model = model,
                        systemPrompt = systemPrompt,
                        userPrompt = chunk,
                        temperature = temp,
                        maxTokens = 4096,
                        log = log,
                    )
                }
            translatedParts.add(out.trim())
        }
        return translatedParts.joinToString("\n\n")
    }

    /** Hỏi đáp / tóm tắt / phân tích chương bằng extension nhóm `ai`. */
    fun askAi(
        plugin: PluginEntity,
        chapterTitle: String,
        chapterText: String,
        question: String,
        log: EngineLogger,
    ): String {
        val cfg = plugin.config ?: emptyMap()
        val provider = detectProvider(plugin)
        val apiKey = cfg["API_KEY"]?.trim().orEmpty()
        if (apiKey.isBlank()) error("Chưa nhập API Key trong Cài đặt nguồn của ${plugin.name}")

        val model = cfg["MODEL"]?.trim().orEmpty().ifBlank { defaultModelFor(provider) }
        val level = cfg["LEVEL"].orEmpty()
        val temp =
            when {
                level.contains("0.2") || level.contains("Chính xác", ignoreCase = true) -> 0.2
                level.contains("0.9") || level.contains("Sáng tạo", ignoreCase = true) -> 0.9
                else -> 0.6
            }
        val maxTokens = cfg["MAX_TOKENS"]?.trim()?.toIntOrNull()?.coerceIn(256, 8192) ?: 2048
        val sysPrompt =
            cfg["SYSTEM_PROMPT"]?.trim().orEmpty().ifBlank {
                "Bạn là trợ lý AI đọc truyện thông minh. Trả lời bằng tiếng Việt rõ ràng, súc tích dựa trên nội dung chương truyện được cung cấp."
            }
        val snippet = chapterText.trim().take(12_000)
        val userPrompt =
            buildString {
                if (chapterTitle.isNotBlank()) append("Chương: ").append(chapterTitle).append("\n\n")
                if (snippet.isNotBlank()) append("Nội dung chương:\n").append(snippet).append("\n\n")
                append("Yêu cầu của người đọc: ").append(question.trim())
            }
        return callLlm(
            provider = provider,
            apiKey = apiKey,
            model = model,
            systemPrompt = sysPrompt,
            userPrompt = userPrompt,
            temperature = temp,
            maxTokens = maxTokens,
            log = log,
        )
    }

    fun detectProvider(plugin: PluginEntity): String {
        val key = "${plugin.uuid.orEmpty()} ${plugin.name.orEmpty()} ${plugin.source.orEmpty()}".lowercase()
        return when {
            "gemini" in key || "google" in key -> "gemini"
            "claude" in key || "anthropic" in key -> "claude"
            "deepseek" in key -> "deepseek"
            "grok" in key || "x.ai" in key -> "grok"
            "deepl" in key -> "deepl"
            else -> "openai"
        }
    }

    private fun defaultModelFor(provider: String): String =
        when (provider) {
            "gemini" -> "gemini-2.5-flash"
            "claude" -> "claude-3-5-haiku-latest"
            "deepseek" -> "deepseek-chat"
            "grok" -> "grok-3-mini"
            "deepl" -> "deepl-free"
            else -> "gpt-4o-mini"
        }

    private fun splitIntoChunks(
        text: String,
        maxChars: Int,
    ): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (para in text.split("\n")) {
            if (sb.length + para.length + 1 > maxChars && sb.isNotEmpty()) {
                out.add(sb.toString())
                sb.clear()
            }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(para)
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }

    @Suppress("LongParameterList")
    private fun callLlm(
        provider: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxTokens: Int,
        log: EngineLogger,
    ): String =
        when (provider) {
            "gemini" -> callGemini(apiKey, model, systemPrompt, userPrompt, temperature, maxTokens, log)
            "claude" -> callClaude(apiKey, model, systemPrompt, userPrompt, temperature, maxTokens, log)
            "deepseek" ->
                callOpenAiCompat(
                    endpoint = "https://api.deepseek.com/v1/chat/completions",
                    apiKey = apiKey,
                    model = model,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    log = log,
                )
            "grok" ->
                callOpenAiCompat(
                    endpoint = "https://api.x.ai/v1/chat/completions",
                    apiKey = apiKey,
                    model = model,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    log = log,
                )
            else ->
                callOpenAiCompat(
                    endpoint = "https://api.openai.com/v1/chat/completions",
                    apiKey = apiKey,
                    model = model,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    log = log,
                )
        }

    @Suppress("LongParameterList")
    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxTokens: Int,
        log: EngineLogger,
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val body =
            buildJsonObject {
                put(
                    "system_instruction",
                    buildJsonObject {
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
                    },
                )
                put(
                    "contents",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("role", "user")
                                put("parts", buildJsonArray { add(buildJsonObject { put("text", userPrompt) }) })
                            },
                        )
                    },
                )
                put(
                    "generationConfig",
                    buildJsonObject {
                        put("temperature", temperature)
                        put("maxOutputTokens", maxTokens)
                    },
                )
            }.toString()
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = url,
                    body = body.encodeToByteArray(),
                    bodyContentType = "application/json; charset=UTF-8",
                ),
                log,
            )
        val txt = res.body.decodeToString()
        if (res.code !in 200..299) error("Gemini lỗi (${res.code}): ${extractApiError(txt)}")
        val root = json.parseToJsonElement(txt).jsonObject
        val parts =
            root["candidates"]
                ?.jsonArray
                ?.firstOrNull()
                ?.jsonObject
                ?.get("content")
                ?.jsonObject
                ?.get("parts")
                ?.jsonArray
        return parts?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }?.joinToString("")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: error("Gemini không trả về nội dung")
    }

    @Suppress("LongParameterList")
    private fun callClaude(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxTokens: Int,
        log: EngineLogger,
    ): String {
        val body =
            buildJsonObject {
                put("model", model)
                put("max_tokens", maxTokens)
                put("temperature", temperature)
                put("system", systemPrompt)
                put(
                    "messages",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("role", "user")
                                put("content", userPrompt)
                            },
                        )
                    },
                )
            }.toString()
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = "https://api.anthropic.com/v1/messages",
                    headers =
                        mapOf(
                            "x-api-key" to apiKey,
                            "anthropic-version" to "2023-06-01",
                        ),
                    body = body.encodeToByteArray(),
                    bodyContentType = "application/json; charset=UTF-8",
                ),
                log,
            )
        val txt = res.body.decodeToString()
        if (res.code !in 200..299) error("Claude lỗi (${res.code}): ${extractApiError(txt)}")
        val root = json.parseToJsonElement(txt).jsonObject
        val content = root["content"]?.jsonArray
        return content?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }?.joinToString("")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: error("Claude không trả về nội dung")
    }

    @Suppress("LongParameterList")
    private fun callOpenAiCompat(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxTokens: Int,
        log: EngineLogger,
    ): String {
        val body =
            buildJsonObject {
                put("model", model)
                put("temperature", temperature)
                put("max_tokens", maxTokens)
                put(
                    "messages",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("role", "system")
                                put("content", systemPrompt)
                            },
                        )
                        add(
                            buildJsonObject {
                                put("role", "user")
                                put("content", userPrompt)
                            },
                        )
                    },
                )
            }.toString()
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = endpoint,
                    headers = mapOf("Authorization" to "Bearer $apiKey"),
                    body = body.encodeToByteArray(),
                    bodyContentType = "application/json; charset=UTF-8",
                ),
                log,
            )
        val txt = res.body.decodeToString()
        if (res.code !in 200..299) error("AI API lỗi (${res.code}): ${extractApiError(txt)}")
        val root = json.parseToJsonElement(txt).jsonObject
        return root["choices"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("message")
            ?.jsonObject
            ?.get("content")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: error("AI không trả về nội dung")
    }

    private fun callDeepL(
        apiKey: String,
        model: String,
        text: String,
        log: EngineLogger,
    ): String {
        val host = if (model.contains("pro", ignoreCase = true) && !apiKey.endsWith(":fx")) "api.deepl.com" else "api-free.deepl.com"
        val body =
            buildJsonObject {
                put("text", JsonArray(listOf(JsonPrimitive(text))))
                put("target_lang", "VI")
            }.toString()
        val res =
            httpExecute(
                HttpSpec(
                    method = "POST",
                    url = "https://$host/v2/translate",
                    headers = mapOf("Authorization" to "DeepL-Auth-Key $apiKey"),
                    body = body.encodeToByteArray(),
                    bodyContentType = "application/json; charset=UTF-8",
                ),
                log,
            )
        val txt = res.body.decodeToString()
        if (res.code !in 200..299) error("DeepL lỗi (${res.code}): ${extractApiError(txt)}")
        val root = json.parseToJsonElement(txt).jsonObject
        return root["translations"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: error("DeepL không trả về bản dịch")
    }

    private fun extractApiError(body: String): String =
        runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val err = obj["error"]
            when (err) {
                is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> err.contentOrNull
                else -> obj["message"]?.jsonPrimitive?.contentOrNull
            } ?: body.take(160)
        }.getOrDefault(body.take(160))
}
