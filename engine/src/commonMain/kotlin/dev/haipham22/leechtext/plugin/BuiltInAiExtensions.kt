package dev.haipham22.leechtext.plugin

import dev.haipham22.leechtext.action.AiProviderService
import dev.haipham22.leechtext.entities.PluginConfigSpec
import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.util.PluginPersistence

/**
 * Danh mục 11 extension AI Dịch (`DỊCH`) & AI Trợ lý (`AI`) tích hợp sẵn giống hệt vBook iOS:
 * - Nhóm `translate` (DỊCH): Grok Translate, DeepSeek Translate, Claude Translate,
 *   ChatGPT Translate, Gemini Translate, DeepL Translate (có API Key, chọn Model, Thể loại truyện & Prompt dịch riêng).
 * - Nhóm `ai` (AI): Grok AI, DeepSeek AI, Claude AI, ChatGPT AI, Gemini AI
 *   (có API Key, chọn Model, Mức độ sáng tạo, Độ dài trả lời & System Prompt riêng).
 */
object BuiltInAiExtensions {
    private val GENRE_NAMES = AiProviderService.GENRE_OPTIONS.map { it.first }

    fun defaultExtensions(): List<PluginEntity> =
        listOf(
            translateExt(
                uuid = "builtin-translate-gemini",
                name = "Gemini Translate",
                source = "https://ai.google.dev",
                models = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
                describe = "Dịch truyện bằng Google Gemini (hỗ trợ API Key & prompt dịch theo từng thể loại)",
            ),
            translateExt(
                uuid = "builtin-translate-chatgpt",
                name = "ChatGPT Translate",
                source = "https://platform.openai.com",
                models = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini"),
                describe = "Dịch truyện bằng OpenAI ChatGPT (hỗ trợ API Key & prompt dịch theo từng thể loại)",
            ),
            translateExt(
                uuid = "builtin-translate-claude",
                name = "Claude Translate",
                source = "https://platform.claude.com",
                models = listOf("claude-3-5-haiku-latest", "claude-3-7-sonnet-latest"),
                describe = "Dịch truyện bằng Anthropic Claude (văn phong mượt, hỗ trợ prompt từng thể loại)",
            ),
            translateExt(
                uuid = "builtin-translate-deepseek",
                name = "DeepSeek Translate",
                source = "https://platform.deepseek.com",
                models = listOf("deepseek-chat", "deepseek-reasoner"),
                describe = "Dịch truyện bằng DeepSeek (tối ưu tiếng Trung -> tiếng Việt, giá siêu rẻ)",
            ),
            translateExt(
                uuid = "builtin-translate-grok",
                name = "Grok Translate",
                source = "https://console.x.ai",
                models = listOf("grok-3-mini", "grok-3"),
                describe = "Dịch truyện bằng xAI Grok (hỗ trợ API Key & prompt theo từng thể loại)",
            ),
            translateExt(
                uuid = "builtin-translate-deepl",
                name = "DeepL Translate",
                source = "https://www.deepl.com",
                models = listOf("deepl-free", "deepl-pro"),
                describe = "Dịch nhanh bằng DeepL API (nhập DeepL API Key trong Cài đặt nguồn)",
            ),
            aiExt(
                uuid = "builtin-ai-gemini",
                name = "Gemini AI",
                source = "https://ai.google.dev",
                models = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
                describe = "Trợ lý đọc truyện Google Gemini (tóm tắt chương, hỏi đáp nhân vật & cốt truyện)",
            ),
            aiExt(
                uuid = "builtin-ai-chatgpt",
                name = "ChatGPT AI",
                source = "https://platform.openai.com",
                models = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini"),
                describe = "Trợ lý đọc truyện OpenAI ChatGPT (tùy chỉnh mức độ sáng tạo & API Key)",
            ),
            aiExt(
                uuid = "builtin-ai-claude",
                name = "Claude AI",
                source = "https://platform.claude.com",
                models = listOf("claude-3-5-haiku-latest", "claude-3-7-sonnet-latest"),
                describe = "Trợ lý đọc truyện Anthropic Claude (phân tích sâu cốt truyện & nhân vật)",
            ),
            aiExt(
                uuid = "builtin-ai-deepseek",
                name = "DeepSeek AI",
                source = "https://platform.deepseek.com",
                models = listOf("deepseek-chat", "deepseek-reasoner"),
                describe = "Trợ lý đọc truyện DeepSeek AI (hỗ trợ mức độ suy luận & API Key)",
            ),
            aiExt(
                uuid = "builtin-ai-grok",
                name = "Grok AI",
                source = "https://console.x.ai",
                models = listOf("grok-3-mini", "grok-3"),
                describe = "Trợ lý đọc truyện xAI Grok (tùy chỉnh mức độ phân tích & API Key)",
            ),
        )

    private fun translateExt(
        uuid: String,
        name: String,
        source: String,
        models: List<String>,
        describe: String,
    ): PluginEntity =
        PluginEntity(
            uuid = uuid,
            name = name,
            author = "Audiotext",
            version = 1.0,
            source = source,
            regex = "^$",
            describe = describe,
            language = "vi",
            group = "translate",
            supportUpdate = false,
            checked = true,
            extraScripts = mapOf("translate.js" to "// Built-in AI Translate provider"),
            config =
                mutableMapOf(
                    "API_KEY" to "",
                    "MODEL" to models.first(),
                    "GENRE" to GENRE_NAMES.first(),
                    "PROMPT" to "",
                    "TEMPERATURE" to "0.3",
                ),
            configSpec =
                linkedMapOf(
                    "API_KEY" to
                        PluginConfigSpec(
                            title = "API Key",
                            subtitle = "Nhập API Key lấy từ $source",
                            default = "",
                            mode = "input",
                            format = "text",
                        ),
                    "MODEL" to
                        PluginConfigSpec(
                            title = "Mô hình AI (Model)",
                            subtitle = "Chọn mô hình dịch phù hợp tốc độ và chất lượng",
                            default = models.first(),
                            values = models,
                            mode = "select",
                        ),
                    "GENRE" to
                        PluginConfigSpec(
                            title = "Thể loại truyện (Prompt dịch)",
                            subtitle = "Chọn thể loại để AI dùng đúng văn phong & cách xưng hô",
                            default = GENRE_NAMES.first(),
                            values = GENRE_NAMES,
                            mode = "select",
                        ),
                    "PROMPT" to
                        PluginConfigSpec(
                            title = "Prompt dịch tùy chỉnh",
                            subtitle = "Ghi yêu cầu bổ sung (vd: giữ tên nhân vật Hán-Việt, xưng ta - ngươi...)",
                            default = "",
                            mode = "input",
                            format = "text",
                        ),
                    "TEMPERATURE" to
                        PluginConfigSpec(
                            title = "Mức độ sáng tạo (Temperature)",
                            subtitle = "0.1 = sát nghĩa, 0.3 = tự nhiên (khuyên dùng), 0.7 = bay bổng",
                            default = "0.3",
                            values = listOf("0.1", "0.3", "0.5", "0.7"),
                            mode = "select",
                        ),
                ),
        )

    private fun aiExt(
        uuid: String,
        name: String,
        source: String,
        models: List<String>,
        describe: String,
    ): PluginEntity =
        PluginEntity(
            uuid = uuid,
            name = name,
            author = "Audiotext",
            version = 1.0,
            source = source,
            regex = "^$",
            describe = describe,
            language = "vi",
            group = "ai",
            supportUpdate = false,
            checked = true,
            extraScripts = mapOf("ai.js" to "// Built-in AI Assistant provider"),
            config =
                mutableMapOf(
                    "API_KEY" to "",
                    "MODEL" to models.first(),
                    "LEVEL" to "Cân bằng (0.6)",
                    "MAX_TOKENS" to "2048",
                    "SYSTEM_PROMPT" to "",
                ),
            configSpec =
                linkedMapOf(
                    "API_KEY" to
                        PluginConfigSpec(
                            title = "API Key",
                            subtitle = "Nhập API Key lấy từ $source",
                            default = "",
                            mode = "input",
                            format = "text",
                        ),
                    "MODEL" to
                        PluginConfigSpec(
                            title = "Mô hình AI (Model)",
                            subtitle = "Chọn mô hình AI trợ lý đọc truyện",
                            default = models.first(),
                            values = models,
                            mode = "select",
                        ),
                    "LEVEL" to
                        PluginConfigSpec(
                            title = "Mức độ trả lời",
                            subtitle = "Chính xác (0.2) • Cân bằng (0.6) • Sáng tạo (0.9)",
                            default = "Cân bằng (0.6)",
                            values = listOf("Chính xác (0.2)", "Cân bằng (0.6)", "Sáng tạo (0.9)"),
                            mode = "select",
                        ),
                    "MAX_TOKENS" to
                        PluginConfigSpec(
                            title = "Độ dài tối đa (Tokens)",
                            subtitle = "Giới hạn độ dài câu trả lời của AI",
                            default = "2048",
                            values = listOf("1024", "2048", "4096"),
                            mode = "select",
                        ),
                    "SYSTEM_PROMPT" to
                        PluginConfigSpec(
                            title = "Prompt hệ thống tùy chỉnh",
                            subtitle = "Tùy biến vai trò & phong cách trả lời của trợ lý AI",
                            default = "",
                            mode = "input",
                            format = "text",
                        ),
                ),
        )

    /**
     * Nạp sẵn danh mục AI Dịch & AI Trợ lý mặc định vào [pluginManager] nếu chưa tồn tại.
     * Nếu người dùng đã chỉnh API Key / Prompt trước đó, giữ nguyên bản trên đĩa không ghi đè.
     */
    fun ensureSeeded(
        pluginManager: PluginManager,
        log: EngineLogger,
    ) {
        val existingUuids = pluginManager.list().mapNotNull { it.uuid }.toSet()
        val persistence = PluginPersistence(log)
        for (ext in defaultExtensions()) {
            if (ext.uuid !in existingUuids) {
                runCatching {
                    persistence.saveAtomic(ext)
                    pluginManager.add(ext)
                }
            }
        }
    }
}
