package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.HardwareKeyboardPreferences
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HardwareKeyboardSettingsContent(onBack: () -> Unit) {
    val context = LocalContext.current
    var options by remember { mutableStateOf(HardwareKeyboardPreferences.read(context)) }
    var toolbarScale by remember { mutableStateOf(options.toolbarScale) }
    fun save(key: String, value: Boolean) {
        HardwareKeyboardPreferences.set(context, key, value)
        options = HardwareKeyboardPreferences.read(context)
    }
    KeyboardSettingsScaffold("物理键盘", onBack, preview = true,
        example = com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Hardware) { modifier ->
        Column(modifier.settingsVerticalScroll()
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("语言与语音", style = MaterialTheme.typography.titleMedium)
            HardwareOption("Ctrl + 空格", "依次切换已启用的语言（单独轻按 Shift 默认切换中/英）", options.ctrlSpace) {
                save("ctrl_space", it)
            }
            HardwareOption(
                "右 Alt 按住说话",
                "按住右 Alt 约 0.26 秒后开麦听写，松开自动上屏（短按或配合组合键不会误触）",
                options.rightAltVoiceHold,
            ) { save("right_alt_voice_hold", it) }

            Text("工具快捷键", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor("工具快捷键", bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            HardwareOption("Ctrl / Alt 组合键", "关闭后下面这些组合键交给应用", options.toolShortcuts) { save("tool_shortcuts", it) }
            Text("Ctrl + .：切换中英文标点（英文模式固定半角）。\nCtrl + 回车：发送。\nAlt + V：打开或关闭剪贴板，方向键选择，回车粘贴并关闭，Esc 取消。\nAlt + H：开始或停止语音输入。\nSYM 键（全键盘手机）：打开或关闭符号页。", style = MaterialTheme.typography.bodyMedium)

            Text("候选翻页", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor("候选翻页", bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            Text("有候选时用点亮的按键翻页（组词时左右方向键默认直接切换候选）",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HardwareToggleChip("− / =", "减号和等号", "hardware-page_minus_equals", options.pageMinusEquals) {
                    save("page_minus_equals", it)
                }
                HardwareToggleChip("[ / ]", "中括号", "hardware-page_brackets", options.pageBrackets) {
                    save("page_brackets", it)
                }
                HardwareToggleChip(", / .", "逗号和句号", "hardware-page_comma_period", options.pageCommaPeriod) {
                    save("page_comma_period", it)
                }
            }

            Text("候选快选", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor("候选快选", bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            Text("组词时快速选中当前页候选，当前方案把该键用作编码键时自动让位",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HardwareOption("分号选第 2 候选", "组词时按 ; 选中第 2 个候选（微软双拼等分号编码方案自动避让）",
                options.selectSecondSemicolon) { save("select_second_semicolon", it) }
            HardwareOption("单引号选第 3 候选", "组词时按 ' 选中第 3 个候选（候选不足 3 个时仍作拼音分词）",
                options.selectThirdApostrophe) { save("select_third_apostrophe", it) }
            Text("开启双拼/全拼辅助码后，组词时按 ` 键进入形码筛选（空闲时仍输入反引号）。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text("浮窗与浮条", style = MaterialTheme.typography.titleMedium)
            HardwareOption("候选跟随光标", "候选窗显示在光标旁边，并自动避开输入行", options.followCursor) { save("follow_cursor", it) }
            HardwareOption("实体键盘联想", "上屏后在候选浮窗显示中文联想词（不影响屏幕键盘联想）", options.showAssociations) { save("show_associations", it) }
            HardwareOption("靠边停靠", "浮条真正贴到左、右或底边时自动停靠", options.dockAtEdge) { save("dock_edge", it) }
            HardwareOption("锁定浮窗位置", "工具条固定在当前位置", options.lockPosition) { save("lock_position", it) }
            HardwareOption("闲置半透明", "3 秒无操作后浮条变半透明，点击输入框或触摸浮条恢复", options.idleFade) { save("idle_fade", it) }
            Text(if (options.lockPosition) "长按语言键选择语言。" else "浮条任意位置均可拖动；长按语言键选择语言。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text("浮条按钮", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.settingsSearchAnchor("浮条按钮", bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
            Text("点亮 = 常驻显示；未点亮 = 收起时藏进「⋯」。点「⋯」展开全部按钮，3 秒无操作自动收起。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HardwareToggleChip("屏幕键盘", "展开屏幕键盘", "hardware-btn-keyboard", !options.collapseKeyboard) {
                    save("collapse_keyboard", !it)
                }
                HardwareToggleChip("语言", "语言键", "hardware-btn-language", !options.collapseLanguage) {
                    save("collapse_language", !it)
                }
                HardwareToggleChip("设置", "设置", "hardware-btn-settings", !options.collapseSettings) {
                    save("collapse_settings", !it)
                }
                HardwareToggleChip("表情", "表情", "hardware-btn-emoji", !options.collapseEmoji) {
                    save("collapse_emoji", !it)
                }
                HardwareToggleChip("剪贴板", "剪贴板", "hardware-btn-clipboard", !options.collapseClipboard) {
                    save("collapse_clipboard", !it)
                }
                HardwareToggleChip(
                    label = "语音",
                    anchorKey = "语音输入",
                    tag = "hardware-btn-voice",
                    selected = !options.collapseVoice,
                ) { save("collapse_voice", !it) }
            }

            Row(
                Modifier.settingsSearchAnchor("浮条大小", bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("浮条大小", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (kotlin.math.abs(toolbarScale - 1f) > 0.01f) {
                    ResetDefaultCapsuleButton {
                        toolbarScale = 1f
                        HardwareKeyboardPreferences.setFloat(context, "toolbar_scale", 1f)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Slider(
                    value = toolbarScale,
                    onValueChange = {
                        toolbarScale = it
                        HardwareKeyboardPreferences.setFloat(context, "toolbar_scale", it)
                    },
                    valueRange = 0.8f..1.5f,
                    track = { state ->
                        androidx.compose.material3.SliderDefaults.Track(
                            sliderState = state,
                            drawStopIndicator = null,
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.Text("${(toolbarScale * 100).roundToInt()}%", Modifier.padding(start = 12.dp))
            }

            Text("游戏与直通", style = MaterialTheme.typography.titleMedium)
            HardwareOption("游戏直通", "在游戏里不弹键盘，按键直接给游戏",
                options.gamePassthrough) { save("game_passthrough", it) }
            PassthroughAppsSection(options.passthroughApps) { app, on ->
                HardwareKeyboardPreferences.setPassthroughApp(context, app, on)
                options = HardwareKeyboardPreferences.read(context)
            }
        }
    }
}

@Composable
private fun HardwareToggleChip(
    label: String,
    anchorKey: String,
    tag: String,
    selected: Boolean,
    enabled: Boolean = true,
    onToggle: (Boolean) -> Unit,
) {
    SettingsChoiceChip(
        selected = selected,
        enabled = enabled,
        onClick = { onToggle(!selected) },
        label = label,
        modifier = Modifier
            .settingsSearchAnchor(anchorKey, bleed = 6.dp, bleedVertical = 4.dp)
            .testTag(tag),
    )
}

@Composable
private fun HardwareOption(title: String, detail: String, checked: Boolean,
                           /** 当前用不上时写原因：整行置灰、点不动，原因写在说明下面；存的值不变。 */
                           lockMessage: String? = null, onChange: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.settingsSearchAnchor(title, bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth()
            .toggleable(checked, enabled = lockMessage == null, role = Role.Switch, onValueChange = onChange)
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp).alpha(if (lockMessage == null) 1f else 0.6f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                lockMessage?.let { SettingsLockNote(it) }
            }
            Switch(checked = checked, onCheckedChange = null, enabled = lockMessage == null)
        }
    }
}

/**
 * 按应用直通（#265）：游戏直通认不出的应用（远程桌面、没标成游戏的模拟器）单独打开。
 * 列出最近最多 5 个用实体键盘打字的应用以及已开启直通的应用；不申请应用列表权限。
 */
@Composable
private fun PassthroughAppsSection(selected: Set<String>, onChange: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    // 进这一页时锁住展示列表顺序，避免开关后条目跳走或立刻消失。
    val initialApps = remember { (HardwareKeyboardPreferences.recentApps(context) + selected.sorted()).distinct() }
    val apps = remember(initialApps, selected) { (initialApps + selected.sorted()).distinct() }
    Text("按应用直通", style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.settingsSearchAnchor("按应用直通", bleed = 8.dp, bleedVertical = 4.dp).fillMaxWidth())
    Text("打开的应用里不弹键盘，按键直接给应用。先在目标应用里用实体键盘敲几个字，再回来这里打开（保留最近 5 个应用）。",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (apps.isEmpty()) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Text(
                "暂无记录。切到远程桌面或模拟器等应用用实体键盘按几下，返回此处即可勾选直通。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(14.dp),
            )
        }
    } else {
        apps.forEach { app ->
            val checked = app in selected
            val label = remember(app) { passthroughAppLabel(context, app) }
            val hasDistinctLabel = label != app
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().testTag("hardware-passthrough-app:$app")
                    .toggleable(checked, role = Role.Switch) { onChange(app, it) }
                    .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        androidx.compose.material3.Text(label, style = MaterialTheme.typography.titleSmall)
                        if (hasDistinctLabel) {
                            androidx.compose.material3.Text(app, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = checked, onCheckedChange = null)
                }
            }
        }
    }
}

/** 应用名；查不到（Android 11+ 包可见性限制或已卸载）时回退包名。 */
private fun passthroughAppLabel(context: android.content.Context, packageName: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrDefault(packageName)
