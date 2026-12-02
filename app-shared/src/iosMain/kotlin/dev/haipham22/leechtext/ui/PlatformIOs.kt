package dev.haipham22.leechtext.ui

import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

/**
 * Actual iOS cho các expect app-shared (P5.3).
 * Picker: chưa có UI native — trả null, caller fallback user gõ tay path
 * (cùng behavior Android hiện tại).
 */

/** iOS: decode qua Skia (skiko bundle với Compose iOS) — giống desktop. */
actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? = runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

/** iOS: không foreground service — trả false để queue tự tải bằng coroutine (như desktop). */
@Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant") // parity expect/actual — Android service sau này dùng
actual fun startPlatformDownload(
    url: String,
    chapterRange: String?,
): Boolean = false // NOSONAR — expect/actual symmetry

/** Chỉ desktop — ẩn cài đặt chỉ desktop (Calibre/Kindlegen). */
actual val IS_DESKTOP_PLATFORM: Boolean = false

/** iOS marker true. */
actual val IS_IOS: Boolean = true

/** iOS: UIApplication.openURL. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun openUrl(url: String) {
    runCatching {
        val nsUrl = platform.Foundation.NSURL(string = url)
        platform.UIKit.UIApplication.sharedApplication.openURL(nsUrl)
    }
}

/** iOS: share sheet (UIActivityViewController) từ root VC. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun shareFile(path: String) {
    runCatching {
        val url = platform.Foundation.NSURL.fileURLWithPath(path)
        val activity = platform.UIKit.UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        platform.UIKit.UIApplication.sharedApplication.keyWindow?.rootViewController
            ?.presentViewController(activity, animated = true, completion = null)
    }
}

/** Giữ strong reference cho delegate (UIKit.delegate là weak — không giữ sẽ bị GC ngay trước khi user chọn file). */
private var activePickerDelegate: platform.UIKit.UIDocumentPickerDelegateProtocol? = null

/** Tìm UIViewController đang hiển thị trên cùng (hỗ trợ iOS 15+ multi-scene + modal stack). */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
internal fun topMostIosViewController(): platform.UIKit.UIViewController? {
    val app = platform.UIKit.UIApplication.sharedApplication
    val sceneWindow =
        app.connectedScenes
            .filterIsInstance<platform.UIKit.UIWindowScene>()
            .flatMap { it.windows.filterIsInstance<platform.UIKit.UIWindow>() }
            .firstOrNull { it.isKeyWindow() }
    var top = (sceneWindow ?: app.keyWindow)?.rootViewController ?: return null
    while (top.presentedViewController != null) {
        top = top.presentedViewController!!
    }
    return top
}

/** Danh sách UTType cho phép chọn trong Files picker theo đuôi file yêu cầu. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun contentTypesForExtensions(extensions: Set<String>): List<platform.UniformTypeIdentifiers.UTType> {
    val types = LinkedHashSet<platform.UniformTypeIdentifiers.UTType>()
    for (ext in extensions) {
        val clean = ext.trim().removePrefix(".").lowercase()
        if (clean.isEmpty()) continue
        if (clean == "zip") {
            types.add(platform.UniformTypeIdentifiers.UTTypeZIP)
            types.add(platform.UniformTypeIdentifiers.UTTypeArchive)
        }
        platform.UniformTypeIdentifiers.UTType.typeWithFilenameExtension(clean)?.let { types.add(it) }
    }
    // Luôn kèm UTTypeData / UTTypeItem để file .zip tải từ Safari/Chrome/GitHub (đôi khi bị gán public.data) luôn bấm chọn được
    types.add(platform.UniformTypeIdentifiers.UTTypeData)
    types.add(platform.UniformTypeIdentifiers.UTTypeItem)
    return types.toList()
}

/** iOS: UIDocumentPicker save — chọn chỗ lưu file export. */
@Suppress("UNUSED_PARAMETER")
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
internal actual fun pickSaveFile(
    title: String,
    defaultName: String,
    onResult: (String?) -> Unit,
) {
    platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
        runCatching {
            val ext = defaultName.substringAfterLast('.', "")
            val types = contentTypesForExtensions(if (ext.isNotEmpty()) setOf(ext) else emptySet())
            val picker =
                platform.UIKit.UIDocumentPickerViewController(
                    forOpeningContentTypes = types,
                    asCopy = true,
                )
            val delegate =
                object : platform.darwin.NSObject(), platform.UIKit.UIDocumentPickerDelegateProtocol {
                    override fun documentPicker(
                        controller: platform.UIKit.UIDocumentPickerViewController,
                        didPickDocumentsAtURLs: List<*>,
                    ) {
                        activePickerDelegate = null
                        val url = didPickDocumentsAtURLs.firstOrNull() as? platform.Foundation.NSURL
                        onResult(url?.path)
                    }

                    override fun documentPickerWasCancelled(controller: platform.UIKit.UIDocumentPickerViewController) {
                        activePickerDelegate = null
                        onResult(null)
                    }
                }
            activePickerDelegate = delegate
            picker.delegate = delegate
            val presenter = topMostIosViewController()
            if (presenter != null) {
                presenter.presentViewController(picker, animated = true, completion = null)
            } else {
                activePickerDelegate = null
                onResult(null)
            }
        }.onFailure {
            activePickerDelegate = null
            onResult(null)
        }
    }
}

// title: desktop JFileChooser dùng — iOS chưa hỗ trợ chọn thư mục (parity expect/actual)
@Suppress("UNUSED_PARAMETER")
internal actual fun pickDirectory(
    title: String,
    onResult: (String?) -> Unit,
) {
    onResult(null)
}

// title: desktop FileDialog dùng — iOS photo picker riêng không nhận title (parity expect/actual)
@Suppress("UNUSED_PARAMETER")
internal actual fun pickImageFile(
    title: String,
    onResult: (String?) -> Unit,
) {
    onResult(null)
}

@Suppress("UNUSED_PARAMETER")
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
internal actual fun pickOpenFile(
    title: String,
    extensions: Set<String>,
    onResult: (String?) -> Unit,
) {
    platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
        runCatching {
            val types = contentTypesForExtensions(extensions)
            val picker =
                platform.UIKit.UIDocumentPickerViewController(
                    forOpeningContentTypes = types,
                    asCopy = true,
                )
            picker.allowsMultipleSelection = false
            val delegate =
                object : platform.darwin.NSObject(), platform.UIKit.UIDocumentPickerDelegateProtocol {
                    override fun documentPicker(
                        controller: platform.UIKit.UIDocumentPickerViewController,
                        didPickDocumentsAtURLs: List<*>,
                    ) {
                        activePickerDelegate = null
                        val url = didPickDocumentsAtURLs.firstOrNull() as? platform.Foundation.NSURL
                        onResult(url?.path)
                    }

                    override fun documentPickerWasCancelled(controller: platform.UIKit.UIDocumentPickerViewController) {
                        activePickerDelegate = null
                        onResult(null)
                    }
                }
            activePickerDelegate = delegate
            picker.delegate = delegate
            val presenter = topMostIosViewController()
            if (presenter != null) {
                presenter.presentViewController(picker, animated = true, completion = null)
            } else {
                activePickerDelegate = null
                onResult(null)
            }
        }.onFailure {
            activePickerDelegate = null
            onResult(null)
        }
    }
}

/** iOS: chưa override locale — dùng locale hệ thống. language: JVM/Android shim dùng. */
@Suppress("UNUSED_PARAMETER") // parity expect/actual
internal actual fun appLanguageProviders(language: String): Array<ProvidedValue<*>> = emptyArray()
