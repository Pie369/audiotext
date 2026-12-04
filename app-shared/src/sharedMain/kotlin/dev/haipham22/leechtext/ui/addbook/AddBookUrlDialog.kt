package dev.haipham22.leechtext.ui.addbook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.PluginManager
import dev.haipham22.leechtext.resources.Res
import dev.haipham22.leechtext.resources.action_add
import dev.haipham22.leechtext.resources.action_cancel
import dev.haipham22.leechtext.resources.action_close
import dev.haipham22.leechtext.resources.add_url_add_and_download
import dev.haipham22.leechtext.resources.add_url_add_multi
import dev.haipham22.leechtext.resources.add_url_fetch
import dev.haipham22.leechtext.resources.add_url_hint
import dev.haipham22.leechtext.resources.add_url_in_library
import dev.haipham22.leechtext.resources.add_url_paste
import dev.haipham22.leechtext.resources.add_url_title
import dev.haipham22.leechtext.resources.chapters_count
import dev.haipham22.leechtext.ui.components.atoms.CoverImage
import dev.haipham22.leechtext.ui.model.UiText
import dev.haipham22.leechtext.ui.model.asString
import dev.haipham22.leechtext.ui.model.tone
import dev.haipham22.leechtext.ui.queue.DownloadQueueState
import dev.haipham22.leechtext.ui.theme.MonoFont
import org.jetbrains.compose.resources.stringResource

/**
 * Dialog dán link truyện web (1 link để xem trước + tự tìm cài plugin vBook, hoặc nhiều link
 * mỗi dòng 1 URL để thêm nhanh hàng loạt vào tủ sách).
 */
@Composable
fun AddBookUrlDialog(
    log: EngineLogger,
    pluginManager: PluginManager,
    queueState: DownloadQueueState,
    onBookAdded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val addState =
        remember {
            AddBookState(
                DefaultComponentContext(LifecycleRegistry().apply { resume() }),
                log = log,
                pluginManager = pluginManager,
            )
        }
    val clipboard = LocalClipboardManager.current

    // Tự kiểm tra sách đã có trong thư viện chưa khi loadInfo xong
    LaunchedEffect(addState.status, addState.properties) {
        if (addState.status is AddBookState.Status.Ready) {
            addState.checkInLibrary()
        } else if (addState.status is AddBookState.Status.Done) {
            onBookAdded()
        }
    }

    val lines =
        addState.url
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    val isMulti = lines.size > 1
    val isLoading = addState.status is AddBookState.Status.LoadingInfo

    AlertDialog(
        onDismissRequest = {
            addState.cancel()
            onDismiss()
        },
        title = { Text(stringResource(Res.string.add_url_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = addState.url,
                    onValueChange = { addState.url = it },
                    placeholder = {
                        Text(
                            stringResource(Res.string.add_url_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFont()),
                    minLines = 2,
                    maxLines = 5,
                    enabled = !isLoading,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotEmpty()) {
                                    addState.url = pasted
                                }
                            },
                            enabled = !isLoading,
                        ) {
                            Icon(
                                Icons.Filled.ContentPaste,
                                contentDescription = stringResource(Res.string.add_url_paste),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(4.dp))
                        OutlinedButton(onClick = { addState.cancel() }) {
                            Text(stringResource(Res.string.action_cancel))
                        }
                    } else if (isMulti) {
                        Button(
                            onClick = {
                                addState.addUrlsToLibrary(lines)
                                onBookAdded()
                            },
                        ) {
                            Text(stringResource(Res.string.add_url_add_multi, lines.size))
                        }
                    } else {
                        Button(
                            onClick = { addState.loadInfo(loadChapters = true, autoInstall = true) },
                            enabled = lines.isNotEmpty(),
                        ) {
                            Text(stringResource(Res.string.add_url_fetch))
                        }
                    }
                }

                // Trạng thái / lỗi
                addState.message?.let { msg ->
                    Text(
                        msg.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color =
                        when (msg.tone()) {
                            UiText.Tone.ERROR -> MaterialTheme.colorScheme.error
                            UiText.Tone.SUCCESS -> MaterialTheme.colorScheme.primary
                            UiText.Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                val failed = addState.status as? AddBookState.Status.Failed
                if (failed != null) {
                    Text(
                        failed.error.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                // Preview thông tin truyện khi fetch thành công
                val book = addState.properties
                if (book != null && (addState.status is AddBookState.Status.Ready || addState.status is AddBookState.Status.Done)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        CoverImage(
                            book.cover,
                            log = log,
                            modifier = Modifier.size(width = 72.dp, height = 108.dp).clip(MaterialTheme.shapes.small),
                            refererOrigin = book.url,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                book.name ?: "?",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            book.author?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                stringResource(Res.string.chapters_count, book.size),
                                fontFamily = MonoFont(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            book.introduce?.takeIf { it.isNotBlank() }?.let {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { addState.addToLibrary() },
                            enabled = !addState.inLibrary,
                        ) {
                            Text(
                                stringResource(
                                    if (addState.inLibrary) Res.string.add_url_in_library else Res.string.action_add,
                                ),
                            )
                        }
                        val bookUrl = book.url
                        if (!bookUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    if (!addState.inLibrary) addState.addToLibrary()
                                    queueState.enqueue(listOf(bookUrl))
                                    onBookAdded()
                                    onDismiss()
                                },
                            ) {
                                Text(stringResource(Res.string.add_url_add_and_download))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                addState.cancel()
                onDismiss()
            }) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}
