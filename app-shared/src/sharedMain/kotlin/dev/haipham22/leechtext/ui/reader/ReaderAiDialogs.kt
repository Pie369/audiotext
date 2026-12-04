package dev.haipham22.leechtext.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.action.AiProviderService
import dev.haipham22.leechtext.entities.PluginEntity
import dev.haipham22.leechtext.plugin.util.PluginPersistence
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.library.LibraryState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dialog Dịch AI chương hiện tại — chọn extension DỊCH, thể loại truyện, prompt & API Key. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderAiTranslateDialog(
    state: LibraryState,
    chapterText: String,
    onApplyTranslation: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val providers =
        remember {
            state.pluginManager.list().filter { it.group == "translate" }
        }
    var selected by remember {
        mutableStateOf(
            providers.firstOrNull { !it.config?.get("API_KEY").isNullOrBlank() } ?: providers.firstOrNull(),
        )
    }
    var genre by remember(selected?.uuid) {
        mutableStateOf(selected?.config?.get("GENRE").orEmpty().ifBlank { AiProviderService.GENRE_OPTIONS.first().first })
    }
    var customPrompt by remember(selected?.uuid) {
        mutableStateOf(selected?.config?.get("PROMPT").orEmpty())
    }
    var apiKeyInput by remember(selected?.uuid) {
        mutableStateOf(selected?.config?.get("API_KEY").orEmpty())
    }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var translated by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Dịch AI chương này") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (providers.isEmpty()) {
                    Text(
                        "Chưa có tiện ích Dịch AI nào. Hãy kiểm tra mục Nguồn → Dịch AI.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text("Chọn AI Dịch", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        providers.forEach { p ->
                            val hasKey = !p.config?.get("API_KEY").isNullOrBlank()
                            FilterChip(
                                selected = selected?.uuid == p.uuid,
                                onClick = { selected = p },
                                label = { Text(if (hasKey) "${p.name} ✓" else p.name.orEmpty()) },
                            )
                        }
                    }

                    Text("Thể loại truyện (Prompt dịch)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AiProviderService.GENRE_OPTIONS.forEach { (gName, _) ->
                            FilterChip(
                                selected = genre == gName,
                                onClick = { genre = gName },
                                label = { Text(gName, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("API Key (${selected?.name.orEmpty()})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = customPrompt,
                        onValueChange = { customPrompt = it },
                        label = { Text("Prompt bổ sung (tùy chọn)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Đang dịch bằng ${selected?.name}…", style = MaterialTheme.typography.labelSmall)
                    }
                    errorMsg?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    translated?.let { result ->
                        HorizontalDivider()
                        Text("Bản dịch xem trước:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                result.take(1500) + if (result.length > 1500) "\n…" else "",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (translated != null) {
                Button(onClick = {
                    onApplyTranslation(translated!!)
                    onDismiss()
                }) { Text("Áp dụng vào chương") }
            } else {
                Button(
                    enabled = !busy && selected != null && apiKeyInput.isNotBlank(),
                    onClick = {
                        val plugin = selected ?: return@Button
                        busy = true
                        errorMsg = null
                        scope.launch {
                            try {
                                val updatedPlugin = saveAiPluginConfig(plugin, apiKeyInput, mapOf("GENRE" to genre, "PROMPT" to customPrompt), state)
                                val out =
                                    withContext(IoDispatcher) {
                                        AiProviderService.translateChapter(
                                            plugin = updatedPlugin,
                                            chapterText = chapterText,
                                            log = state.log,
                                            genreOverride = genre,
                                            promptOverride = customPrompt,
                                        )
                                    }
                                translated = out
                            } catch (e: Exception) {
                                errorMsg = e.message ?: "Dịch AI thất bại"
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Dịch chương") }
            }
        },
        dismissButton = {
            OutlinedButton(enabled = !busy, onClick = onDismiss) { Text("Đóng") }
        },
    )
}

/** Dialog Trợ lý AI — tóm tắt chương, phân tích nhân vật, hỏi đáp tự do về chương đang đọc. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderAiAssistantDialog(
    state: LibraryState,
    chapterTitle: String,
    chapterText: String,
    onDismiss: () -> Unit,
) {
    val providers = remember { state.pluginManager.list().filter { it.group == "ai" } }
    var selected by remember {
        mutableStateOf(
            providers.firstOrNull { !it.config?.get("API_KEY").isNullOrBlank() } ?: providers.firstOrNull(),
        )
    }
    var apiKeyInput by remember(selected?.uuid) { mutableStateOf(selected?.config?.get("API_KEY").orEmpty()) }
    var question by remember { mutableStateOf("Tóm tắt ngắn gọn nội dung chính của chương này.") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Trợ lý AI đọc truyện") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Chọn mô hình AI", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    providers.forEach { p ->
                        val hasKey = !p.config?.get("API_KEY").isNullOrBlank()
                        FilterChip(
                            selected = selected?.uuid == p.uuid,
                            onClick = { selected = p },
                            label = { Text(if (hasKey) "${p.name} ✓" else p.name.orEmpty()) },
                        )
                    }
                }
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("API Key (${selected?.name.orEmpty()})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Tóm tắt chương" to "Tóm tắt ngắn gọn nội dung chính và các sự kiện quan trọng trong chương này.",
                        "Nhân vật" to "Liệt kê các nhân vật xuất hiện trong chương này và mối quan hệ/hành động chính của họ.",
                        "Giải thích thuật ngữ" to "Giải thích các thuật ngữ, cảnh giới, chiêu thức hoặc điển tích khó hiểu trong chương này.",
                    ).forEach { (label, prompt) ->
                        FilterChip(
                            selected = question == prompt,
                            onClick = { question = prompt },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Câu hỏi cho AI") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                errorMsg?.let { err ->
                    Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                answer?.let { ans ->
                    HorizontalDivider()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(ans, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && selected != null && apiKeyInput.isNotBlank() && question.isNotBlank(),
                onClick = {
                    val plugin = selected ?: return@Button
                    busy = true
                    errorMsg = null
                    scope.launch {
                        try {
                            val updatedPlugin = saveAiPluginConfig(plugin, apiKeyInput, emptyMap(), state)
                            answer =
                                withContext(IoDispatcher) {
                                    AiProviderService.askAi(
                                        plugin = updatedPlugin,
                                        chapterTitle = chapterTitle,
                                        chapterText = chapterText,
                                        question = question,
                                        log = state.log,
                                    )
                                }
                        } catch (e: Exception) {
                            errorMsg = e.message ?: "Không gọi được AI"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text("Hỏi AI") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Đóng") }
        },
    )
}

private suspend fun saveAiPluginConfig(
    plugin: PluginEntity,
    apiKey: String,
    extra: Map<String, String>,
    state: LibraryState,
): PluginEntity {
    val cfg = HashMap(plugin.config ?: emptyMap())
    cfg["API_KEY"] = apiKey.trim()
    extra.forEach { (k, v) -> cfg[k] = v }
    val updated = plugin.copy(config = cfg)
    withContext(IoDispatcher) {
        runCatching {
            PluginPersistence(state.log).saveAtomic(updated)
            state.pluginManager.add(updated)
        }
    }
    return updated
}
