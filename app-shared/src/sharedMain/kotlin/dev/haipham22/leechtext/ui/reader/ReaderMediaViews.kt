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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.Http
import dev.haipham22.leechtext.ui.IS_IOS
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.decodeImageBitmap
import dev.haipham22.leechtext.ui.openUrl
import kotlinx.coroutines.withContext

/** Loại nội dung chương để chọn giao diện phù hợp (truyện chữ / truyện tranh / phim-video). */
enum class ChapterMediaKind { NOVEL, COMIC, VIDEO }

/** 1 nguồn phát video/phim trích từ plugin (HLS .m3u8, MP4, YouTube, embed...). */
data class VideoStreamItem(
    val title: String,
    val url: String,
    val type: String,
    val referer: String? = null,
    val userAgent: String? = null,
)

private val IMG_TAG_REGEX = Regex("""<img\b[^>]*\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val VIDEO_TAG_REGEX =
    Regex("""<video\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val ATTR_SRC_REGEX = Regex("""\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val ATTR_TITLE_REGEX = Regex("""\bdata-title=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val ATTR_TYPE_REGEX = Regex("""\bdata-type=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val ATTR_REFERER_REGEX = Regex("""\bdata-referer=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val ATTR_UA_REGEX = Regex("""\bdata-ua=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

private fun unescapeAttr(raw: String): String = raw
    .replace("&quot;", "\"")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .trim()

/** Trích toàn bộ URL trang truyện tranh từ HTML `<img src="...">` (giữ nguyên `#referrerpolicy=...` để loader xử lý). */
fun extractComicImageUrls(rawHtml: String): List<String> {
    if (rawHtml.isBlank()) return emptyList()
    return IMG_TAG_REGEX
        .findAll(rawHtml)
        .map { unescapeAttr(it.groupValues[1]) }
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
        val src = ATTR_SRC_REGEX.find(attrs)?.groupValues?.get(1)?.let(::unescapeAttr).orEmpty()
        if (src.isNotEmpty()) {
            val title = ATTR_TITLE_REGEX.find(attrs)?.groupValues?.get(1)?.let(::unescapeAttr)?.ifBlank { null } ?: "Server ${idx + 1}"
            val type = ATTR_TYPE_REGEX.find(attrs)?.groupValues?.get(1)?.let(::unescapeAttr)?.ifBlank { null } ?: "video"
            val referer = ATTR_REFERER_REGEX.find(attrs)?.groupValues?.get(1)?.let(::unescapeAttr)?.ifBlank { null }
            val userAgent = ATTR_UA_REGEX.find(attrs)?.groupValues?.get(1)?.let(::unescapeAttr)?.ifBlank { null }
            out.add(VideoStreamItem(title = title, url = src, type = type, referer = referer, userAgent = userAgent))
        }
    }
    if (out.isNotEmpty()) return out
    val trimmed = rawHtml.trim()
    val lower = trimmed.lowercase()
    val isDirectUrl =
        (trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
            (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains("youtube.com") || lower.contains("youtu.be"))
    val isHlsDataUri =
        lower.startsWith("data:application/x-mpegurl") ||
            lower.startsWith("data:application/vnd.apple.mpegurl")
    if (isDirectUrl || isHlsDataUri) {
        val type =
            when {
                lower.contains(".m3u8") || isHlsDataUri -> "m3u8"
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

/** Lấy origin (`https://domain.com/`) từ URL truyện/nguồn để gửi Referer khi tải ảnh truyện tranh. */
internal fun originRefererFor(url: String?): String? {
    val clean = url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
    val origin = Regex("""^(https?://[^/]+)""").find(clean)?.groupValues?.get(1) ?: return null
    return "$origin/"
}

// Cache nhỏ 30 trang truyện tranh gần nhất để cuộn mượt, không tốn RAM quá mức
private val comicPageCache = LinkedHashMap<String, ImageBitmap>()

private fun fetchComicBitmapAttempt(
    cleanUrl: String,
    referer: String?,
    log: EngineLogger,
): ImageBitmap? = runCatching {
    val http =
        Http(log)
            .get(cleanUrl)
            .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
    if (!referer.isNullOrBlank()) {
        http.header("Referer", referer)
    }
    if (http.statusCode() !in 200..299) return@runCatching null
    val bytes = http.bytes()
    if (bytes.isNotEmpty()) decodeImageBitmap(bytes) else null
}.getOrNull()

private suspend fun loadComicPageBitmap(
    rawUrl: String,
    refererOrigin: String?,
    log: EngineLogger,
): ImageBitmap? = withContext(IoDispatcher) {
    val noReferrer = rawUrl.contains("#referrerpolicy=no-referrer", ignoreCase = true)
    val cleanUrl = rawUrl.substringBefore("#").trim()
    val imgOrigin = originRefererFor(cleanUrl)
    val attempts =
        if (noReferrer) {
            listOf(null)
        } else {
            listOf(refererOrigin, null, imgOrigin).distinct()
        }
    for (ref in attempts) {
        val bmp = fetchComicBitmapAttempt(cleanUrl, ref, log)
        if (bmp != null) return@withContext bmp
    }
    null
}

/**
 * Trình đọc Truyện Tranh (Manga / Manhwa / Webtoon) cuộn dọc toàn chiều rộng:
 * - Tải ảnh mượt từng trang, giữ đúng tỷ lệ gốc, hỗ trợ `#referrerpolicy=no-referrer` (imggo.net / TruyenVN)
 *   và tự thử lại với Referer nguồn truyện / không Referer cho các CDN truyện tranh (NetTruyen, TruyenQQ, CManga...).
 * - Không hiện nút TTS Audio.
 */
@Composable
fun ComicChapterView(
    imageUrls: List<String>,
    log: EngineLogger,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    refererOrigin: String? = null,
    hasPrevChapter: Boolean = false,
    hasNextChapter: Boolean = false,
    onPrevChapter: (() -> Unit)? = null,
    onNextChapter: (() -> Unit)? = null,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(Color(0xFF0E0E10)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(imageUrls, key = { idx, u -> "$idx-$u" }) { index, imgUrl ->
            ComicPageItem(
                url = imgUrl,
                refererOrigin = refererOrigin,
                pageNumber = index + 1,
                totalPages = imageUrls.size,
                log = log,
            )
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Hết chương (${imageUrls.size} trang)",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.65f),
                )
                if (onPrevChapter != null || onNextChapter != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onPrevChapter != null) {
                            OutlinedButton(onClick = onPrevChapter, enabled = hasPrevChapter) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Chương trước")
                            }
                        }
                        if (onNextChapter != null) {
                            Button(onClick = onNextChapter, enabled = hasNextChapter) {
                                Text("Chương sau")
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComicPageItem(
    url: String,
    refererOrigin: String?,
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
        val bmp = loadComicPageBitmap(url, refererOrigin, log)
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
        val ratio = (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.12f, 4.0f)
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

private const val VLC_IOS_APP_STORE_URL = "https://apps.apple.com/app/vlc-media-player/id650377962"
private const val VLC_DESKTOP_URL = "https://www.videolan.org/vlc/"

/**
 * Trình xem Phim / Video chuyên biệt cho các extension `type = video`:
 * - Chọn server/chất lượng (HLS .m3u8, MP4, Embed, YouTube).
 * - Nút "Xem phim ngay" (iOS: AVPlayer toàn màn hình ngay trong app kèm Referer/UA; PC: trình phát HLS.js).
 * - Nút "Mở bằng VLC" (iOS: deep-link VLC for Mobile; PC: mở trực tiếp ứng dụng VLC cài trên máy).
 * - Nút "Trình duyệt" & "Chép link" + chuyển Tập trước / Danh sách tập / Tập sau.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoChapterView(
    streams: List<VideoStreamItem>,
    chapterTitle: String,
    modifier: Modifier = Modifier,
    episodePosition: String? = null,
    hasPrevEpisode: Boolean = false,
    hasNextEpisode: Boolean = false,
    onPrevEpisode: (() -> Unit)? = null,
    onNextEpisode: (() -> Unit)? = null,
    onPickEpisode: (() -> Unit)? = null,
) {
    var selectedIdx by remember(streams) { mutableIntStateOf(0) }
    var copied by remember(streams) { mutableStateOf(false) }
    var vlcMissing by remember(streams) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val current = streams.getOrNull(selectedIdx) ?: streams.firstOrNull()

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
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
                if (!episodePosition.isNullOrBlank()) {
                    Text(
                        episodePosition,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    chapterTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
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
                                onClick = {
                                    selectedIdx = i
                                    copied = false
                                    vlcMissing = false
                                },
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                vlcMissing = false
                                openVideoStream(
                                    url = current.url,
                                    title = chapterTitle,
                                    referer = current.referer,
                                    userAgent = current.userAgent,
                                )
                            },
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (IS_IOS) "Xem trong app" else "Xem phim ngay")
                        }
                        FilledTonalButton(
                            onClick = {
                                val launched =
                                    openVideoInVlc(
                                        url = current.url,
                                        title = chapterTitle,
                                        referer = current.referer,
                                    )
                                vlcMissing = !launched
                            },
                        ) {
                            Icon(Icons.Filled.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Mở bằng VLC")
                        }
                    }
                    if (vlcMissing) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                if (IS_IOS) {
                                    "Chưa tìm thấy app VLC trên iPhone/iPad. Hãy cài VLC Media Player hoặc dùng nút \"Xem trong app\"."
                                } else {
                                    "Chưa tìm thấy VLC trên máy tính. Hãy cài VLC Media Player hoặc dùng nút \"Xem phim ngay\"."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                            TextButton(
                                onClick = {
                                    openUrl(if (IS_IOS) VLC_IOS_APP_STORE_URL else VLC_DESKTOP_URL)
                                },
                            ) {
                                Text(if (IS_IOS) "Tải VLC trên App Store" else "Tải VLC Media Player")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { openVideoInBrowser(current.url) }) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Trình duyệt")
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
                        "Không tìm thấy luồng phim cho tập này",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                if (onPrevEpisode != null || onNextEpisode != null || onPickEpisode != null) {
                    HorizontalDivider(Modifier.padding(top = 4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onPrevEpisode != null) {
                            OutlinedButton(onClick = onPrevEpisode, enabled = hasPrevEpisode) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tập trước")
                            }
                        }
                        if (onPickEpisode != null) {
                            OutlinedButton(onClick = onPickEpisode) {
                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Chọn tập")
                            }
                        }
                        if (onNextEpisode != null) {
                            OutlinedButton(onClick = onNextEpisode, enabled = hasNextEpisode) {
                                Text("Tập sau")
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
