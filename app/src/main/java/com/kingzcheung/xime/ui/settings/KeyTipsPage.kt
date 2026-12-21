package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode

/** 一条技巧：[how] 怎么按，[what] 会怎样；[jumps] 是 [what] 里可点的「」指路（见 [settingsJumpText]）。 */
internal data class KeyTip(val how: String, val what: String, val jumps: List<String> = emptyList())

/** 一组技巧，对应「按键技巧」页里的一个分组。 */
internal data class KeyTipGroup(val title: String, val tips: List<KeyTip>)

/**
 * 「按键技巧」页的内容（用户 10-31：Shift、Ctrl 的高级操作很多人不知道，要有地方说明）。
 * 方向、时长跟着实际设置写（角标长按/反转、符号键时限），不写死默认值。
 * Z X C V 角标 11-02 并进「按键符号」的滑动动作预设，不再算 Ctrl 的用法，这里不写。
 */
internal fun keyTipGroups(settings: KeyboardInputPreferences): List<KeyTipGroup> {
    val upper = when {
        settings.symbolInputMode == SymbolInputMode.LONG_PRESS -> "长按"
        settings.reverseSymbolSwipe -> "上拉"
        else -> "下拉"
    }
    val lower = if (settings.reverseSymbolSwipe) "下拉" else "上拉"
    val clearSwipe = when {
        settings.effectiveDeleteSwipeTop == com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.CLEAR ->
            if (settings.reverseSymbolSwipe) "上拉" else "下拉"
        settings.effectiveDeleteSwipeBottom == com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.CLEAR ->
            if (settings.reverseSymbolSwipe) "下拉" else "上拉"
        else -> if (settings.deleteSwipeReversed) "上拉" else "下拉"
    }
    val restoreSwipe = when {
        settings.effectiveDeleteSwipeBottom == com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.UNDO ->
            if (settings.reverseSymbolSwipe) "下拉" else "上拉"
        settings.effectiveDeleteSwipeTop == com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.UNDO ->
            if (settings.reverseSymbolSwipe) "上拉" else "下拉"
        else -> if (settings.deleteSwipeReversed) "下拉" else "上拉"
    }
    val hold = "%.1f".format(com.kingzcheung.xime.ui.keyboard.normalizeSymbolKeyHoldSeconds(settings.symbolKeyHoldSeconds))
    return listOf(
        KeyTipGroup("候选与整句", listOf(
            KeyTip("按住首候选拖选局部", "整句里某个词不对时，按住首候选错字拖动选定局部直接重选，不用全删重打。"),
            KeyTip("划笔画筛选生僻字", "在候选区或开启按键区笔画筛选后直接划横竖撇捺折，快速筛出目标汉字。"),
            KeyTip("长按候选", "确认后删掉这个词的学习记录。"),
        )),
        KeyTipGroup("常用手势与底栏", listOf(
            KeyTip("${upper}字母键", "输入键上方的角标；${lower}输入下方的角标。"),
            KeyTip("删除键左滑", "按住删除键向左滑动，按滑动距离连续删除多个字，松手前拉回可取消。"),
            KeyTip("删除键${clearSwipe}", "清空输入框，${restoreSwipe}可撤回。"),
            KeyTip("回车键长按与上下滑", "开启「回车发送」时长按发送键直接换行；上下滑可自由绑定发送、换行、剪贴板等动作。"),
            KeyTip("长按空格左右拖", "移动光标，配合 Shift 或 Ctrl 可扩选文字。"),
            KeyTip("底部留白区左右滑 / 长按", "全面屏底部留白区整条支持滑动移光标与长按拖选，左右两侧可放自定义快捷按钮。"),
            KeyTip("长按语言键", "弹出语言列表。"),
        )),
        KeyTipGroup("Shift", listOf(
            // 「点一下 Shift 锁定大写」开着时点一下就是锁定（用户 11-23）。
            *(if (settings.shiftTapLocks) arrayOf(KeyTip("点一下 Shift", "大写锁定，再点一下解除。"))
            else arrayOf(KeyTip("点一下 Shift", "下一个字母大写，打完自动回到小写。"),
                KeyTip("连点两下 Shift", "大写锁定，再点一下解除。"))),
            KeyTip("按住 Shift 再点字母", "按住期间一直是大写。"),
            KeyTip("从 Shift 拖到字母上松手", "只把这一个字母打成大写。"),
            KeyTip("按住 Shift 看候选", "有英文的候选换成英文。"),
            KeyTip("从 Shift 拖到候选上松手", "这条候选有英文就上屏英文。"),
            KeyTip("长按空格移光标时按住 Shift", "选中文字。"),
        )),
        KeyTipGroup("Ctrl(!@# 或 123 键)", buildList {
            add(KeyTip("按住 !@# 或 123", "开启对应键的 Ctrl 开关后，按满 $hold 秒键面切换为 Ctrl 快捷提示。"))
            add(KeyTip("按住 Ctrl 拖到字母上松手", "触发该字母的 Ctrl 快捷动作，默认发 Ctrl+字母（如 Ctrl+C 复制），可在各键「按键快捷动作」里修改。"))
            add(KeyTip("按住 Ctrl 点空格或拖到空格", "默认切换中英文，和电脑端 Ctrl+空格 一致，也可在空格键「按键快捷动作」里自定义。"))
            add(KeyTip("按住 Ctrl 点回车", "默认发送消息，同 Ctrl+回车。"))
            add(KeyTip("按住 Ctrl 点删除", "默认删掉前一个词，同 Ctrl+删除。"))
            add(KeyTip("长按空格移光标时按住 Ctrl", "扩选文字，同按住 Shift。"))
            add(KeyTip("短按 !@# / 123", "$hold 秒内、没拖动就松手照常打开符号面板或数字键盘。"))
        }),
        KeyTipGroup("九键与合并键(14 键 / 乱序十七)", buildList {
            add(KeyTip("按住 !@# 拖到数字键上松手", "1 关闭、2 刷新、3 重做、4 全选、5 剪切、6 查找、7 撤销、8 复制、9 粘贴。"))
            // 「去掉 0 键，回车加高」开着时没有「下一项」键，这两条不写（用户 11-15）。
            if (!settings.t9MergeZeroIntoEnter) {
                add(KeyTip("长按「下一项」", "同按住 Shift，候选换成英文。"))
                add(KeyTip("从「下一项」拖到候选上松手", "这条候选有英文就上屏英文。"))
            } else if (settings.cornerSymbolInput) {
                add(KeyTip("回车${if (settings.reverseSymbolSwipe) "上拉" else "下拉"}", "打 0，打字选词时不接。0 键已去掉，见「九键与 14 键 › 去掉 0 键，回车加高」。",
                    listOf("九键与 14 键 › 去掉 0 键，回车加高")))
            }
            add(KeyTip("合并键左右滑", "14 键、乱序十七或自定义合并键上，点按智能模糊匹配，左右滑精准输出左/右侧字母。"))
            add(KeyTip("双拼辅助码「辅」键", "开启辅助码后点候选栏右侧「辅」进入形码筛选（物理键盘按 ` 键），合并键同样支持点按模糊筛、左右滑精准筛。"))
        }),
        KeyTipGroup("悬浮语音与快捷工具", listOf(
            KeyTip("悬浮语音小把手拖动 / 长按", "拖动底部小横条可自由贴边移动（贴底松手自动翻到上方），长按小横条弹出大小、透明度与快捷设置。"),
            KeyTip("单钮语音球四向滑动", "轻点或按住说话，上下左右四向滑动可自定义删除连删、清空、发送、换行、空格、防误触锁定等动作。"),
            KeyTip("剪贴板与常用语长按拆字", "在剪贴板或常用语卡片上长按可把长文本智能拆词，勾选需要的片段一键粘贴。"),
            KeyTip("长按工具栏语音卡片", "在工具栏长按语音卡片快捷直达语音同音词纠正设置。"),
        )),
    )
}

/** 「按键技巧」页：按 [keyTipGroups] 分组列出，每条一行「怎么按」加一行「会怎样」。 */
@Composable
internal fun KeyTipsSettings() {
    val settings = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        keyTipGroups(settings).forEach { group ->
            SettingsSection(title = group.title, content = {
                group.tips.forEachIndexed { index, tip ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(tip.how, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface)
                        SettingsJumpText(tip.what, tip.jumps, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            })
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun KeyTipsScreen(onBack: () -> Unit) {
    androidx.compose.material3.Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text("按键技巧", modifier = Modifier.settingsSearchTitleAnchor("按键技巧")) },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        androidx.compose.material3.Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .settingsVerticalScroll()
                .padding(16.dp),
        ) {
            KeyTipsSettings()
        }
    }
}
