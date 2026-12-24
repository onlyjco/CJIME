package com.kingzcheung.xime.ui.keyboard

import android.os.Build
import android.util.Size
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestion
import android.widget.inline.InlineContentView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kingzcheung.xime.platform.AndroidPlatform
import com.kingzcheung.xime.service.InlineSuggestionViews

@Composable
fun InlineSuggestionView(
    suggestion: Any?,
    modifier: Modifier = Modifier,
    maxWidthPx: Int = 0,
) {
    if (!AndroidPlatform.inlineSuggestions) return

    val realSuggestion = suggestion as? InlineSuggestion ?: return
    val context = LocalContext.current
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val targetHeightPx = with(density) { maxHeight.toPx().toInt() }.coerceAtLeast(1)

        // InlineSuggestion#inflate 对同一对象只能调用一次（平台限制），
        // 已 inflate 的结果由进程级缓存保存，避免重组/进出组合时重复 inflate 崩溃。
        LaunchedEffect(realSuggestion) {
            InlineSuggestionViews.inflate(
                realSuggestion,
                context,
                Size(ViewGroup.LayoutParams.WRAP_CONTENT, targetHeightPx),
            )
        }

        val view = InlineSuggestionViews[realSuggestion]
        if (view != null) {
            val exactPx = InlineSuggestionViews.exactWidthPx(realSuggestion)
            val cappedPx = if (exactPx != null && maxWidthPx > 0) exactPx.coerceAtMost(maxWidthPx) else exactPx
            val widthModifier = when {
                cappedPx != null && cappedPx > 0 -> Modifier.width(with(density) { cappedPx.toDp() })
                maxWidthPx > 0 -> Modifier.widthIn(max = with(density) { maxWidthPx.toDp() })
                else -> Modifier
            }
            val heightModifier = InlineSuggestionViews.inflatedHeightPx(realSuggestion)
                ?.takeIf { it in 1 until targetHeightPx }
                ?.let { Modifier.height(with(density) { it.toDp() }) } ?: Modifier.fillMaxHeight()
            key(System.identityHashCode(realSuggestion)) {
                AndroidView(
                    factory = {
                        (view.parent as? ViewGroup)?.removeView(view)
                        view
                    },
                    modifier = heightModifier.then(widthModifier),
                    update = { it.keepSurfaceVisible() },
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.R)
private fun InlineContentView.keepSurfaceVisible() {
    if (visibility != View.VISIBLE) visibility = View.VISIBLE
    fun walk(group: ViewGroup) {
        for (i in 0 until group.childCount) {
            when (val child = group.getChildAt(i)) {
                is SurfaceView -> if (child.visibility != View.VISIBLE) child.visibility = View.VISIBLE
                is ViewGroup -> walk(child)
            }
        }
    }
    walk(this)
}

@Composable
fun InlineSuggestionDivider(
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFDADCE0),
) {
    Box(
        modifier = modifier
            .width(1.dp)
            .fillMaxHeight()
            .padding(vertical = 6.dp)
            .background(color),
    )
}
