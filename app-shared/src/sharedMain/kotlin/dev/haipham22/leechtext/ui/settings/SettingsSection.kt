package dev.haipham22.leechtext.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.runtime.Composable
import dev.haipham22.leechtext.resources.Res
import dev.haipham22.leechtext.resources.settings_section_connection
import dev.haipham22.leechtext.resources.settings_section_language
import dev.haipham22.leechtext.resources.settings_section_privacy
import dev.haipham22.leechtext.resources.settings_section_reader
import dev.haipham22.leechtext.resources.settings_section_storage
import dev.haipham22.leechtext.resources.settings_section_syntax
import dev.haipham22.leechtext.resources.settings_section_tools
import dev.haipham22.leechtext.resources.settings_section_trash
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Các trang con của Cài đặt — click hàng trong hub để mở. */
internal enum class SettingsSection(
    val titleRes: StringResource?,
    val fallbackTitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    PERSONALIZATION(null, "Cá nhân hoá", Icons.Filled.Palette),
    BACKUP_SYNC(null, "Đồng bộ & sao lưu", Icons.Filled.CloudSync),
    READER(Res.string.settings_section_reader, "Đọc truyện", Icons.AutoMirrored.Filled.MenuBook),
    CONNECTION(Res.string.settings_section_connection, "Kết nối", Icons.Filled.SettingsEthernet),
    STORAGE(Res.string.settings_section_storage, "Lưu trữ", Icons.Filled.Folder),
    SYNTAX(Res.string.settings_section_syntax, "Cú pháp", Icons.Filled.Code),
    TOOLS(Res.string.settings_section_tools, "Công cụ", Icons.Filled.Construction),
    TRASH(Res.string.settings_section_trash, "Lọc rác", Icons.Filled.FilterAlt),
    PRIVACY(Res.string.settings_section_privacy, "Riêng tư", Icons.Filled.Security),
    LANGUAGE(Res.string.settings_section_language, "Ngôn ngữ", Icons.Filled.Language),
}

/** Tiêu đề section theo ngôn ngữ hiện tại. */
@Composable
internal fun SettingsSection.title(): String = titleRes?.let { stringResource(it) } ?: fallbackTitle
