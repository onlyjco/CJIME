package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kingzcheung.xime.keyboard.ToolbarButtonItem

/** 工具栏与菜单深浅色按钮当前模式：0 浅色，1 深色，2 自动（跟随系统）。 */
val LocalToolbarDarkMode = androidx.compose.runtime.compositionLocalOf { 2 }

/** 是否有未看月报或未读新版本提醒（控制工具栏左侧 CJ 亮红底徽标与设置图标右上角红点）。 */
val LocalToolbarSettingsBadge = androidx.compose.runtime.compositionLocalOf { false }

internal val CjBrandAlertRed = Color(0xFFDC261E)
internal val CjBrandAlertCream = Color(0xFFFFF9EB)

/**
 * 工具栏最左侧品牌菜单图标（对称双括号 + 三加粗圆点）：
 * - 外框视觉尺寸对齐旁侧方案键盘图标（22dp 盒内约 18.8×14.8dp），双括号保留 CJ 品牌轮廓，
 *   内部三个加粗圆点直观传达「更多菜单」语义并与方案键盘图标拉开区分；
 * - 常规态（[highlighted] = false）：单色几何剪影，自动跟随主题与自定义皮肤着色；
 * - 提醒态（[highlighted] = true）：图标本体直接变红（有未看月报或新版本时亮起，看过即恢复）。
 */
@Composable
internal fun CjToolbarBrandIcon(
    highlighted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val leftBracket = remember { Path() }
    val rightBracket = remember { Path() }
    Canvas(modifier = modifier) {
        val box = size.minDimension
        val cx = size.width / 2f
        val fgColor = if (highlighted) CjBrandAlertRed else tint
        // 与旁侧「输入方式」图标（Icons.Outlined.KeyboardAlt，24×24 视口内 x=1..23、y=4..21）
        // 严格对齐宽高与上下边缘，保证工具栏视觉基准线齐平。
        val w = box * (22f / 24f)
        val h = box * (17f / 24f)
        val x0 = cx - w / 2f
        val y0 = (size.height - box) / 2f + box * (4f / 24f)
        val cy = y0 + h / 2f
        val xr = x0 + w
        val ybOuter = y0 + h

        // 左右对称圆角括号厚度与中缝
        val stroke = (h * 0.155f).coerceAtLeast(1.35f)
        val halfGap = w * 0.032f
        val leftEnd = cx - halfGap
        val rightStart = cx + halfGap
        val rOut = h * 0.30f
        val rIn = (rOut - stroke).coerceAtLeast(stroke * 0.45f)
        val rEnd = stroke * 0.28f

        val lXi = x0 + stroke
        val rXi = xr - stroke
        val yt = y0 + stroke
        val yb = ybOuter - stroke

        leftBracket.reset()
        leftBracket.moveTo(leftEnd - rEnd, y0)
        leftBracket.arcTo(Rect(leftEnd - 2f * rEnd, y0, leftEnd, y0 + 2f * rEnd), -90f, 90f, false)
        leftBracket.arcTo(Rect(leftEnd - 2f * rEnd, yt - 2f * rEnd, leftEnd, yt), 0f, 90f, false)
        leftBracket.arcTo(Rect(lXi, yt, lXi + 2f * rIn, yt + 2f * rIn), -90f, -90f, false)
        leftBracket.arcTo(Rect(lXi, yb - 2f * rIn, lXi + 2f * rIn, yb), 180f, -90f, false)
        leftBracket.arcTo(Rect(leftEnd - 2f * rEnd, yb, leftEnd, yb + 2f * rEnd), -90f, 90f, false)
        leftBracket.arcTo(Rect(leftEnd - 2f * rEnd, ybOuter - 2f * rEnd, leftEnd, ybOuter), 0f, 90f, false)
        leftBracket.arcTo(Rect(x0, ybOuter - 2f * rOut, x0 + 2f * rOut, ybOuter), 90f, 90f, false)
        leftBracket.arcTo(Rect(x0, y0, x0 + 2f * rOut, y0 + 2f * rOut), 180f, 90f, false)
        leftBracket.close()

        rightBracket.reset()
        rightBracket.moveTo(rightStart + rEnd, y0)
        rightBracket.arcTo(Rect(xr - 2f * rOut, y0, xr, y0 + 2f * rOut), -90f, 90f, false)
        rightBracket.arcTo(Rect(xr - 2f * rOut, ybOuter - 2f * rOut, xr, ybOuter), 0f, 90f, false)
        rightBracket.arcTo(Rect(rightStart, ybOuter - 2f * rEnd, rightStart + 2f * rEnd, ybOuter), 90f, 90f, false)
        rightBracket.arcTo(Rect(rightStart, yb, rightStart + 2f * rEnd, yb + 2f * rEnd), 180f, 90f, false)
        rightBracket.arcTo(Rect(rXi - 2f * rIn, yb - 2f * rIn, rXi, yb), 90f, -90f, false)
        rightBracket.arcTo(Rect(rXi - 2f * rIn, yt, rXi, yt + 2f * rIn), 0f, -90f, false)
        rightBracket.arcTo(Rect(rightStart, yt - 2f * rEnd, rightStart + 2f * rEnd, yt), 90f, 90f, false)
        rightBracket.arcTo(Rect(rightStart, y0, rightStart + 2f * rEnd, y0 + 2f * rEnd), 180f, 90f, false)
        rightBracket.close()

        drawPath(leftBracket, fgColor)
        drawPath(rightBracket, fgColor)

        // 框内水平居中排布 3 个加粗圆点，传达「更多菜单」语义
        val cavityW = (rXi - lXi).coerceAtLeast(1f)
        val cavityH = (yb - yt).coerceAtLeast(1f)
        val dotRadius = minOf(cavityH * 0.225f, cavityW * 0.105f)
        val dotStep = cavityW * 0.285f
        for (idx in -1..1) {
            drawCircle(
                color = fgColor,
                radius = dotRadius,
                center = Offset(cx + idx * dotStep, cy),
            )
        }
    }
}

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
            val showSettingsBadge = item.button == com.kingzcheung.xime.keyboard.ToolbarButton.SETTINGS &&
                LocalToolbarSettingsBadge.current
            if (showSettingsBadge) {
                Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = vector,
                        contentDescription = contentDescription ?: item.stateLabel(active, toolbarDarkMode),
                        tint = tint,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2.5).dp)
                            .size(6.dp)
                            .background(CjBrandAlertRed, CircleShape),
                    )
                }
            } else {
                Icon(
                    imageVector = vector,
                    contentDescription = contentDescription ?: item.stateLabel(active, toolbarDarkMode),
                    tint = tint,
                    modifier = modifier,
                )
            }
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
