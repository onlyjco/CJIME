package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Quickreply
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kingzcheung.xime.keyboard.ToolbarButtonItem

/** 工具栏与菜单深浅色按钮当前模式：0 浅色，1 深色，2 自动（跟随系统）。 */
val LocalToolbarDarkMode = androidx.compose.runtime.compositionLocalOf { 2 }

/**
 * 工具栏按钮图标统一渲染：内置按钮用 ImageVector 图标（简繁是画成矢量图标的「简」「繁」字）；
 * 自家 AI 回复、AI 改写、翻译插件用宿主的图标（[ownPluginButtonIcon]）；
 * 其它插件按钮优先显示其资源图标（本地文件，coil 加载），无图标用 label 文字兜底。
 */
@Composable
fun ToolbarButtonIcon(
    item: ToolbarButtonItem,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    fontSize: TextUnit = 16.sp,
    /** 开关按钮当前是否开启；全角/半角、简繁、声音、无痕、滑行、玻璃均按状态换图标。 */
    active: Boolean = false,
    /** 是否位于顶部任务栏：全角开启时任务栏圆圈内带「全」字，菜单卡片圆圈内不带字。 */
    inToolbar: Boolean = true,
) {
    val ownPluginIcon = (item as? ToolbarButtonItem.Plugin)?.let { ownPluginButtonIcon(it.id) }
    val toolbarDarkMode = LocalToolbarDarkMode.current
    when {
        // 简繁：图标是当前输出的字「简」或「繁」，画成矢量图标，和旁边图标一样高。
        item is ToolbarButtonItem.Builtin && item.button == com.kingzcheung.xime.keyboard.ToolbarButton.TRADITIONAL -> Icon(
            imageVector = if (active) com.kingzcheung.xime.keyboard.TraditionalGlyphIcon
                else com.kingzcheung.xime.keyboard.SimplifiedGlyphIcon,
            contentDescription = contentDescription ?: item.stateLabel(active, toolbarDarkMode),
            tint = tint,
            modifier = modifier,
        )
        item is ToolbarButtonItem.Builtin -> {
            val vector = when (item.button) {
                com.kingzcheung.xime.keyboard.ToolbarButton.FULL_SHAPE -> when {
                    !active -> com.kingzcheung.xime.keyboard.HalfWidthIcon
                    inToolbar -> com.kingzcheung.xime.keyboard.FullWidthToolbarIcon
                    else -> com.kingzcheung.xime.keyboard.FullWidthIcon
                }
                com.kingzcheung.xime.keyboard.ToolbarButton.SOUND ->
                    if (active) item.button.icon else com.kingzcheung.xime.keyboard.SoundOffXIcon
                com.kingzcheung.xime.keyboard.ToolbarButton.INCOGNITO ->
                    if (active) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility
                com.kingzcheung.xime.keyboard.ToolbarButton.GLIDE ->
                    if (active) item.button.icon else com.kingzcheung.xime.keyboard.GlideOffIcon
                com.kingzcheung.xime.keyboard.ToolbarButton.GLASS ->
                    if (active) item.button.icon else com.kingzcheung.xime.keyboard.GlassOffIcon
                com.kingzcheung.xime.keyboard.ToolbarButton.DARK_MODE -> when (toolbarDarkMode) {
                    0 -> Icons.Outlined.LightMode
                    1 -> Icons.Outlined.DarkMode
                    else -> com.kingzcheung.xime.keyboard.ThemeAutoIcon
                }
                else -> item.button.icon
            }
            Icon(
                imageVector = vector,
                contentDescription = contentDescription ?: item.stateLabel(active, toolbarDarkMode),
                tint = tint,
                modifier = modifier,
            )
        }
        ownPluginIcon != null -> Icon(
            imageVector = ownPluginIcon,
            contentDescription = contentDescription ?: item.label,
            tint = tint,
            modifier = modifier,
        )
        item is ToolbarButtonItem.Plugin -> {
            val context = LocalContext.current
            val icon = item.icon
            when {
                icon?.assetName != null -> AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(icon.assetName)
                        .crossfade(false)
                        .build(),
                    contentDescription = contentDescription ?: item.label,
                    modifier = modifier,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                )
                else -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    Text(
                        text = icon?.text ?: item.label,
                        color = tint,
                        fontSize = fontSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 自家 AI 回复、AI 改写、翻译插件的按钮：用和内置按钮同一套 Outlined 图标，
 * 不再显示插件 manifest 里的单字（应、改、译；用户 2026-11-11 嫌丑）。按按钮 id 认，别人的插件照旧。
 */
internal fun ownPluginButtonIcon(buttonId: String): ImageVector? = when (buttonId) {
    "com.kingzcheung.xime.plugin.ai_reply:open" -> Icons.Outlined.Quickreply
    "com.kingzcheung.xime.plugin.ai_rewrite:open" -> Icons.Outlined.AutoFixHigh
    "com.kingzcheung.xime.plugin.translate:open" -> Icons.Outlined.Translate
    else -> null
}

/** 键盘上显示的名称：全角/半角、简繁、无痕、深浅色开关按当前状态显示，其余按钮用原名称。 */
internal fun ToolbarButtonItem.stateLabel(active: Boolean, darkMode: Int = 2): String = when {
    this is ToolbarButtonItem.Builtin && button == com.kingzcheung.xime.keyboard.ToolbarButton.FULL_SHAPE ->
        if (active) "全角" else "半角"
    this is ToolbarButtonItem.Builtin && button == com.kingzcheung.xime.keyboard.ToolbarButton.TRADITIONAL ->
        if (active) "繁体" else "简体"
    this is ToolbarButtonItem.Builtin && button == com.kingzcheung.xime.keyboard.ToolbarButton.INCOGNITO ->
        if (active) "无痕(开)" else "无痕(关)"
    this is ToolbarButtonItem.Builtin && button == com.kingzcheung.xime.keyboard.ToolbarButton.DARK_MODE ->
        when (darkMode) {
            0 -> "浅色"
            1 -> "深色"
            else -> "深浅自动"
        }
    else -> label
}
