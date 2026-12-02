package dev.haipham22.leechtext.ui.settings

import kotlin.system.exitProcess

internal actual fun launchPlatformMsiUpdate(msiPath: String): Boolean {
    val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
    if (!isWindows) return false
    return runCatching {
        ProcessBuilder("msiexec", "/i", msiPath, "/passive")
            .start()
        exitProcess(0)
        @Suppress("UNREACHABLE_CODE")
        true
    }.getOrDefault(false)
}
