package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import com.kingzcheung.xime.ui.common.CompactActionMenu
import com.kingzcheung.xime.ui.common.CompactActionMenuEntry

internal data class SystemImeOption(
    val id: String,
    val label: String,
    val isCurrent: Boolean,
)

/**
 * 通知根层键盘在锚点按钮旁弹出紧凑型系统输入法切换菜单。
 * 参数为按钮在根坐标系中的矩形（`boundsInRoot()`）。
 */
internal val LocalSystemImePickerOpener = staticCompositionLocalOf<((Rect) -> Unit)?> { null }

internal fun loadEnabledSystemImes(context: Context): List<SystemImeOption> {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return emptyList()
    val pm = context.packageManager
    val defaultImeId = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
    }.getOrNull()
    val list = runCatching { imm.enabledInputMethodList }.getOrDefault(emptyList())
    val seen = LinkedHashSet<String>()
    return buildList {
        for (info in list) {
            if (!seen.add(info.id)) continue
            val label = runCatching { info.loadLabel(pm)?.toString()?.trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: info.serviceInfo?.applicationInfo?.let { runCatching { pm.getApplicationLabel(it).toString().trim() }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
                ?: info.packageName
            val isCurrent = if (!defaultImeId.isNullOrBlank()) info.id == defaultImeId
                else info.packageName == context.packageName
            add(SystemImeOption(id = info.id, label = label, isCurrent = isCurrent))
        }
    }
}

@Composable
internal fun BoxScope.SystemImePickerOverlay(
    anchorInRoot: Rect?,
    rootCoordinates: LayoutCoordinates?,
    accentColor: Color,
    onDismiss: () -> Unit,
    onSelectIme: (String) -> Unit,
    onOpenSystemSettings: () -> Unit,
) {
    if (anchorInRoot == null || anchorInRoot == Rect.Zero) return
    val context = LocalContext.current
    val options = remember(anchorInRoot, context) { loadEnabledSystemImes(context) }
    val rootBounds = rootCoordinates?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
    val localAnchor = Rect(
        left = (anchorInRoot.left - rootBounds.left).coerceAtLeast(0f),
        top = (anchorInRoot.top - rootBounds.top).coerceAtLeast(0f),
        right = (anchorInRoot.right - rootBounds.left).coerceAtLeast(0f),
        bottom = (anchorInRoot.bottom - rootBounds.top).coerceAtLeast(0f),
    )
    val entries = buildList {
        options.forEach { ime ->
            add(
                CompactActionMenuEntry(
                    icon = if (ime.isCurrent) Icons.Default.Check else Icons.Default.Keyboard,
                    label = ime.label,
                    tint = if (ime.isCurrent) accentColor else null,
                    tag = "system-ime-option:${ime.id}",
                    onClick = { if (!ime.isCurrent) onSelectIme(ime.id) },
                )
            )
        }
        add(
            CompactActionMenuEntry(
                icon = Icons.Default.Settings,
                label = "系统输入法设置",
                tint = accentColor,
                tag = "system-ime-open-settings",
                onClick = onOpenSystemSettings,
            )
        )
    }
    CompactActionMenu(
        anchor = localAnchor,
        entries = entries,
        onDismiss = onDismiss,
        modifier = Modifier.matchParentSize().zIndex(30f),
        preferSide = false,
        tag = "system-ime-picker-menu",
    )
}
