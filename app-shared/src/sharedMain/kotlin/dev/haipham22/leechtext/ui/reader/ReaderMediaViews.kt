package dev.haipham22.leechtext.ui.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.Http
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.decodeImageBitmap
import kotlinx.coroutines.withContext

/** Loại nội dung chương để chọn giao diện phù hợp (truyện chữ / truyện tranh / phim-video). */
enum class ChapterMediaKind { NOVEL, COMIC, VIDEO }

/** 1 nguồn phát video/phim trích từ plugin (HLS .m3u8, MP4, YouTube...). */
data class VideoStreamItem(
    val title: String,
    val url: String,
    val type: String,
)

private val IMG_TAG_REGEX = Regex("""<img\b[^>]*\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val VIDEO_TAG_REGEX =
    Regex("""<video\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val ATTR_SRC_REGEX = Regex("""\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val ATTR_TITLE_REGEX = Regex("""\bdata-title=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val ATTR_TYPE_REGEX = Regex("""\bdata-type=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

/** Trích toàn bộ URL trang truyện tranh từ HTML `<img src="...">` (loại bỏ `#referrerpolicy=...`). */
fun extractComicImageUrls(rawHtml: String): List<String> {
    if (rawHtml.isBlank()) return emptyList()
    return IMG_TAG_REGEX
        .findAll(rawHtml)
        .map { it.groupValues[1].replace("&quot;", "\"").replace("&amp;", "&").trim() }
        .filter { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("//") }
        .map { if (it.startsWith("//")) "https:$it" else it }
        .toList()
}

/** Trích toàn bộ nguồn phát video/phim từ `<video ...>` hoặc link stream trực tiếp. */
fun extractVideoStreams(rawHtml: String): List<VideoStreamItem> {
    if (rawHtml.isBlank()) return emptyList()
    val out = ArrayList<VideoStreamItem>()
    VIDEO_TAG_REGEX.findAll(rawHtml).forEachIndexed { idx, m ->
        val attrs = m.groupValues[1]
        val src = ATTR_SRC_REGEX.find(attrs)?.groupValues?.get(1)?.replace("&amp;", "&")?.trim().orEmpty()
        if (src.isNotEmpty()) {
            val title = ATTR_TITLE_REGEX.find(attrs)?.groupValues?.get(1)?.ifBlank { null } ?: "Server ${idx + 1}"
            val type = ATTR_TYPE_REGEX.find(attrs)?.groupValues?.get(1)?.ifBlank { null } ?: "video"
            out.add(VideoStreamItem(title = title, url = src, type = type))
        }
    }
    if (out.isNotEmpty()) return out
    val trimmed = rawHtml.trim()
    val lower = trimmed.lowercase()
    if ((trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
        (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains("youtube.com") || lower.contains("youtu.be"))
    ) {
        val type =
            when {
                lower.contains(".m3u8") -> "m3u8"
                lower.contains(".mp4") -> "mp4"
                lower.contains("youtube") || lower.contains("youtu.be") -> "youtube"
                else -> "video"
            }
        out.add(VideoStreamItem("Phát trực tiếp", trimmed, type))
    }
    return out
}

/** Tự nhận diện chương là Truyện chữ / Truyện tranh / Video-Phim. */
fun detectChapterMediaKind(
    rawHtml: String,
    pluginGroup: String? = null,
): ChapterMediaKind {
    if (extractVideoStreams(rawHtml).isNotEmpty()) return ChapterMediaKind.VIDEO
    if (pluginGroup == "video") return ChapterMediaKind.VIDEO
    val imgs = extractComicImageUrls(rawHtml)
    if (imgs.size >= 2) return ChapterMediaKind.COMIC
    if (pluginGroup == "truyentranh" && imgs.isNotEmpty()) return ChapterMediaKind.COMIC
    return ChapterMediaKind.NOVEL
}

// Cache nhỏ 30 trang truyện tranh gần nhất để cuộn mượt, không tốn RAM quá mức
private val comicPageCache = LinkedHashMap<String, ImageBitmap>()

private suspend fun loadComicPageBitmap(
    rawUrl: String,
    log: EngineLogger,
): ImageBitmap? = withContext(IoDispatcher) {
    val noReferrer = rawUrl.contains("#referrerpolicy=no-referrer", ignoreCase = true)
    val cleanUrl = rawUrl.substringBefore("#").trim()
    runCatching {
        val http = Http(log).get(cleanUrl)
        if (!noReferrer) {
            val host = cleanUrl.substringBefore("/", cleanUrl)
            if (cleanUrl.startsWith("http")) {
                val origin = Regex("""^(https?://[^/]+)""").find(cleanUrl)?.groupValues?.get(1)
                if (origin != null) http.header("Referer", "$origin/")
            }
        }
        val bytes = http.bytes()
        if (bytes.isNotEmpty()) decodeImageBitmap(bytes) else null
    }.getOrNull()
}

/**
 * Trình đọc Truyện Tranh (Manga / Manhwa / Webtoon) cuộn dọc toàn chiều rộng:
 * - Tải ảnh mượt từng trang, giữ đúng tỷ lệ gốc, hỗ trợ `#referrerpolicy=no-referrer` (imggo.net / TruyenVN).
 * - Không hiện nút TTS Audio.
 */
@Composable
fun ComicChapterView(
    imageUrls: List<String>,
    log: EngineLogger,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(Color(0xFF0E0E10)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(imageUrls, key = { idx, u -> "$idx-$u" }) { index, imgUrl ->
            ComicPageItem(
                url = imgUrl,
                pageNumber = index + 1,
                totalPages = imageUrls.size,
                log = log,
            )
        }
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Hết chương (${imageUrls.size} trang)",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun ComicPageItem(
    url: String,
    pageNumber: Int,
    totalPages: Int,
    log: EngineLogger,
) {
    var retryKey by remember { mutableIntStateOf(0) }
    var bitmap by remember(url, retryKey) { mutableStateOf(comicPageCache[url]) }
    var failed by remember(url, retryKey) { mutableStateOf(false) }

    LaunchedEffect(url, retryKey) {
        if (bitmap != null) return@LaunchedEffect
        failed = false
        val bmp = loadComicPageBitmap(url, log)
        if (bmp != null) {
            if (comicPageCache.size >= 30) {
                comicPageCache.keys.firstOrNull()?.let { comicPageCache.remove(it) }
            }
            comicPageCache[url] = bmp
            bitmap = bmp
        } else {
            failed = true
        }
    }

    val bmp = bitmap
    if (bmp != null) {
        val ratio = (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.25f, 3.0f)
        Image(
            bitmap = bmp,
            contentDescription = "Trang $pageNumber/$totalPages",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().aspectRatio(ratio),
        )
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(Color(0xFF18181B))
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Không tải được trang $pageNumber/$totalPages", color = Color.White.copy(alpha = 0.7f))
                    OutlinedButton(onClick = { retryKey++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Thử lại")
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                    Text("Đang tải trang $pageNumber/$totalPages...", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
    }
}

/**
 * Trình xem Phim / Video / YouTube cho các extension `type = video`:
 * - Hiển thị danh sách server/chất lượng (HLS .m3u8, MP4, YouTube).
 * - Nút "Phát ngay" mở trình phát HTML5 HLS.js toàn màn hình (Windows) hoặc AVPlayer/Safari (iOS).
 * - Không áp dụng TTS Audio.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoChapterView(
    streams: List<VideoStreamItem>,
    chapterTitle: String,
    modifier: Modifier = Modifier,
) {
    var selectedIdx by remember(streams) { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val current = streams.getOrNull(selectedIdx) ?: streams.firstOrNull()

    Box(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 4.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    Icons.Filled.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(52.dp),
                )
                Text(
                    chapterTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (streams.size > 1) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        streams.forEachIndexed { i, item ->
                            FilterChip(
                                selected = i == selectedIdx,
                                onClick = { selectedIdx = i },
                                label = { Text("${item.title} (${item.type.uppercase()})") },
                            )
                        }
                    }
                }
                if (current != null) {
                    Text(
                        "Nguồn: ${current.title} · Định dạng ${current.type.uppercase()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { openVideoStream(current.url, chapterTitle) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Phát Video ngay")
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(current.url))
                                copied = true
                            },
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (copied) "Đã chép link!" else "Chép link")
                        }
                    }
                } else {
                    Text(
                        "Không tìm thấy luồng video cho tập này",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
