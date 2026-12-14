package com.kingzcheung.xime.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.theme.VisualStyle

internal val SettingsChipTextStyle = TextStyle(
    fontSize = 13.sp,
    lineHeight = 16.sp,
    fontWeight = FontWeight.Medium,
)

/**
 * 设置页统一可点击标签：
 * 统一 10dp 圆角、13sp Medium 字体；选中时使用 1.5dp 柔和白边/高对比边框（onSurface）与轻微提亮底色，
 * 不叠加对钩图标以避免宽度跳动，并与一级标签的强调色形成清晰层级区分。
 */
@Composable
internal fun SettingsChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        leadingIcon = leadingIcon,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = MaterialTheme.colorScheme.onSurface,
            disabledBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            disabledSelectedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            borderWidth = 0.8.dp,
            selectedBorderWidth = 1.5.dp,
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedLabelColor = MaterialTheme.colorScheme.onSurface,
            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSurface,
        ),
        label = {
            ProvideTextStyle(SettingsChipTextStyle) {
                label()
            }
        },
    )
}

@Composable
internal fun SettingsChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    SettingsChoiceChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, maxLines = 1) },
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
    )
}

/**
 * 通用单排横滑容器：内容没超出一行时与普通 Row 完全一致（不渲染渐变和箭头）；
 * 只有在窄屏、大字体或选项较多真实溢出时，才自动在边缘显示柔和渐变与左右滚动提示箭头。
 * 不根据滚动状态动态改动 Row 右侧 padding，保证滑到尽头时内容宽度恒定、绝不回跳。
 */
@Composable
internal fun ScrollableRowWithHint(
    modifier: Modifier = Modifier,
    fadeColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    horizontalSpacing: Dp = 8.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    var rowHeightPx by remember { mutableIntStateOf(0) }
    val overlayHeight = with(density) { rowHeightPx.toDp() }
    val canScrollBackward = scrollState.maxValue != Int.MAX_VALUE && scrollState.canScrollBackward
    val canScrollForward = scrollState.maxValue != Int.MAX_VALUE && scrollState.canScrollForward
    val leftAlpha by animateFloatAsState(
        targetValue = if (canScrollBackward) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "scrollHintLeftAlpha",
    )
    val rightAlpha by animateFloatAsState(
        targetValue = if (canScrollForward) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "scrollHintRightAlpha",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowHeightPx = it.height }
                .horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (rowHeightPx > 0 && leftAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(26.dp)
                    .height(overlayHeight)
                    .graphicsLayer { alpha = leftAlpha }
                    .background(Brush.horizontalGradient(listOf(fadeColor, Color.Transparent))),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "向左滚动更多",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (rowHeightPx > 0 && rightAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(30.dp)
                    .height(overlayHeight)
                    .graphicsLayer { alpha = rightAlpha }
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, fadeColor, fadeColor))),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "向右滚动更多",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * 视觉样式选择器：移除旧版冗余小预览卡片与选中对钩，材质效果直接在顶部实时键盘预览联动展示。
 */
@Composable
internal fun VisualStylePicker(selected: VisualStyle, onSelect: (VisualStyle) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("视觉样式", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("视觉样式", style = MaterialTheme.typography.labelLarge)
        Text(
            "只改按键与面板材质，效果在顶部实时键盘预览中同步显示。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ScrollableRowWithHint {
            VisualStyle.offered.forEach { style ->
                val isSelected = style == selected
                SettingsChoiceChip(
                    selected = isSelected,
                    onClick = { onSelect(style) },
                    label = style.title,
                    modifier = Modifier
                        .testTag("visual-style-${style.id}")
                        .semantics { this.selected = isSelected },
                )
            }
        }
    }
}
