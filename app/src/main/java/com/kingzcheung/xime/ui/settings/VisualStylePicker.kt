package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.theme.VisualStyle

/**
 * 通用单排横滑容器：内容没超出一行时与普通 Row 完全一致（不渲染渐变和箭头）；
 * 只有在窄屏、大字体或选项较多真实溢出时，才自动在边缘显示柔和渐变与左右滚动提示箭头。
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
    val overlayHeight = with(density) { rowHeightPx.toDp().coerceAtLeast(36.dp) }

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowHeightPx = it.height }
                .horizontalScroll(scrollState)
                .padding(end = if (scrollState.canScrollForward) 24.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (scrollState.canScrollBackward) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(26.dp)
                    .height(overlayHeight)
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
        if (scrollState.canScrollForward) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(30.dp)
                    .height(overlayHeight)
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
 * 视觉样式选择器：移除旧版冗余小预览卡片，材质效果直接在顶部实时键盘预览联动展示。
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
                val isSelected = selected == style
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(style) },
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(style.title, maxLines = 1) },
                    modifier = Modifier
                        .testTag("visual-style-${style.id}")
                        .semantics { this.selected = isSelected },
                )
            }
        }
    }
}
