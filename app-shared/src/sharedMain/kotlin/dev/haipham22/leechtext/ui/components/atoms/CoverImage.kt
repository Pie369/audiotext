package dev.haipham22.leechtext.ui.components.atoms
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.haipham22.leechtext.log.EngineLogger
import dev.haipham22.leechtext.plugin.js.api.Http
import dev.haipham22.leechtext.resources.Res
import dev.haipham22.leechtext.resources.cd_cover
import dev.haipham22.leechtext.ui.IoDispatcher
import dev.haipham22.leechtext.ui.decodeImageBitmap
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.stringResource

/**
 * Cache cover toàn app — chống refetch khi composable dispose/recreate
 * (branch switch BoxWithConstraints, grid recycle, đổi tab).
 * ponytail: không LRU eviction — vài trăm cover ~vài chục MB, thêm khi thiếu memory.
 */
// ponytail: HashMap trần — chỉ truy cập từ main thread (LaunchedEffect), không cần concurrent map
private val coverCache = HashMap<String, ImageBitmap>()

/** Prefix cover file local (user chọn ảnh thay thế) — strip trước khi đọc disk. */
private const val FILE_URL_PREFIX = "file://"

/** Xóa cache 1 cover — đổi ảnh cùng path (replaceCover) phải đọc lại disk,
 * không thì bitmap cũ hiển thị mãi (bug 260906: phải thoát vào lại truyện). */
fun invalidateCoverCache(url: String?) {
    if (url != null) coverCache.remove(url)
}

/**
 * Hiển thị cover từ URL — cache static, decode qua expect/actual
 * (Skia desktop / BitmapFactory Android). Null/failed → placeholder skeleton
 * (surfaceContainerHigh) đúng kích thước ô, không nhảy layout.
 */

/** Fetch + decode cover về bitmap — data URI decode trực tiếp, file path (cover
 * thay thế do user chọn) đọc disk, còn lại qua HTTP. Null = trống/lỗi. */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
private fun decodeDataUri(url: String): ByteArray? = runCatching {
    kotlin.io.encoding.Base64.decode(url.substringAfter(","))
}.getOrNull()

private fun extractOriginUrl(raw: String?): String? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val normalized = if (clean.startsWith("//")) "https:$clean" else clean
    val m = Regex("""^(https?://[^/?#]+)""", RegexOption.IGNORE_CASE).find(normalized) ?: return null
    return m.groupValues[1] + "/"
}

private suspend fun fetchCoverBitmap(
    url: String,
    log: EngineLogger,
    refererOrigin: String? = null,
): ImageBitmap? = withContext(IoDispatcher) {
    runCatching {
        when {
            url.startsWith("data:") -> decodeDataUri(url)?.takeIf { it.isNotEmpty() }?.let(::decodeImageBitmap)

            url.startsWith("/") && !url.startsWith("//") || url.startsWith(FILE_URL_PREFIX) -> {
                val bytes = FileSystem.SYSTEM.read(url.removePrefix(FILE_URL_PREFIX).toPath()) { readByteArray() }
                if (bytes.isNotEmpty()) decodeImageBitmap(bytes) else null
            }

            else -> {
                val noReferrer = url.contains("referrerpolicy=no-referrer", ignoreCase = true)
                val cleanRaw = url.substringBefore("#").trim()
                val cleanUrl = if (cleanRaw.startsWith("//")) "https:$cleanRaw" else cleanRaw
                if (cleanUrl.isEmpty()) return@runCatching null
                val refOrigin = extractOriginUrl(refererOrigin)
                val imgOrigin = extractOriginUrl(cleanUrl)
                val referers =
                    if (noReferrer) {
                        listOf<String?>(null)
                    } else {
                        listOf(refOrigin, null, imgOrigin).distinct()
                    }
                for (ref in referers) {
                    val bmp =
                        runCatching {
                            val http = Http(log).get(cleanUrl)
                            if (!ref.isNullOrBlank()) http.header("Referer", ref)
                            val bytes = http.bytes()
                            if (bytes != null && bytes.isNotEmpty()) decodeImageBitmap(bytes) else null
                        }.getOrNull()
                    if (bmp != null) return@runCatching bmp
                }
                null
            }
        }
    }.getOrNull()
}

@Composable
fun CoverImage(
    url: String?,
    log: EngineLogger,
    modifier: Modifier = Modifier,
    size: Dp? = null,
    refererOrigin: String? = null,
) {
    // File local (cover user thay) → bust theo mtime: replaceCover ghi đè CÙNG path,
    // remember(url) + cache theo url giữ bitmap cũ mãi (bug 260906: thoát vào lại mới thấy)
    val fileBust =
        url?.takeIf { (it.startsWith("/") && !it.startsWith("//")) || it.startsWith(FILE_URL_PREFIX) }?.let {
            runCatching {
                FileSystem.SYSTEM.metadataOrNull(it.removePrefix(FILE_URL_PREFIX).toPath())?.lastModifiedAtMillis
            }.getOrNull()
        }
    var bitmap by remember(url, fileBust) { mutableStateOf(coverCache[url]) }
    var failed by remember(url, fileBust) { mutableStateOf(false) }
    LaunchedEffect(url, fileBust, refererOrigin) {
        if (url.isNullOrBlank() || bitmap != null) return@LaunchedEffect
        val bmp = fetchCoverBitmap(url, log, refererOrigin = refererOrigin)
        if (bmp != null) {
            coverCache[url] = bmp
            bitmap = bmp
        } else {
            failed = true
        }
    }
    val sized = if (size != null) modifier.size(size) else modifier
    val img = bitmap
    if (img != null) {
        Image(
            bitmap = img,
            contentDescription = stringResource(Res.string.cd_cover),
            modifier = sized,
            contentScale = ContentScale.Crop,
        )
    } else {
        // Placeholder + spinner nhỏ khi đang fetch (đỡ nhìn "ô trống chết");
        // fetch fail → skeleton tĩnh, không xoay vĩnh viễn
        Box(sized.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = androidx.compose.ui.Alignment.Center) {
            if (!url.isNullOrBlank() && !failed) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}
