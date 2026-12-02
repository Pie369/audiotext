package dev.haipham22.leechtext.ui.settings

/**
 * Khởi chạy bộ cài cập nhật trên Windows (`msiexec /i <msi> /passive`) và thoát app hiện tại.
 * iOS trả false (người dùng tự tải .ipa và ký lại).
 */
internal expect fun launchPlatformMsiUpdate(msiPath: String): Boolean
