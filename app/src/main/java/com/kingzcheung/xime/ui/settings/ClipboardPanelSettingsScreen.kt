package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Folder
import androidx.compose.material.icons.twotone.Link
import androidx.compose.material.icons.twotone.PhotoLibrary
import androidx.compose.material.icons.twotone.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kingzcheung.xime.clipboard.ClipboardFilter
import com.kingzcheung.xime.clipboard.ClipboardImages
import com.kingzcheung.xime.clipboard.ImageAccessActivity
import com.kingzcheung.xime.clipboard.readClipboardTabOrder
import com.kingzcheung.xime.clipboard.readHiddenClipboardTabs
import com.kingzcheung.xime.clipboard.writeClipboardTabOrder
import com.kingzcheung.xime.clipboard.writeHiddenClipboardTabs
import com.kingzcheung.xime.settings.PerformanceCosts
import com.kingzcheung.xime.clipboard.CLIPBOARD_IMAGE_HEIGHT_KEY
import com.kingzcheung.xime.clipboard.CLIPBOARD_SHOW_IN_BAR_KEY
import com.kingzcheung.xime.clipboard.CLIPBOARD_SPLIT_IN_BAR_KEY
import com.kingzcheung.xime.clipboard.FAVORITE_TRIGGER_CAPSULE_KEY
import com.kingzcheung.xime.clipboard.clipboardShowsInCandidateBar
import com.kingzcheung.xime.clipboard.clipboardSplitsInCandidateBar
import com.kingzcheung.xime.clipboard.favoriteTriggerCapsuleEnabled
import com.kingzcheung.xime.clipboard.ClipboardImageHeight
import com.kingzcheung.xime.clipboard.clipboardImageHeight
import com.kingzcheung.xime.clipboard.CLIPBOARD_RECENT_IMAGE_COUNT_KEY
import com.kingzcheung.xime.clipboard.ClipboardRecentImageCounts
import com.kingzcheung.xime.clipboard.clipboardRecentImageCount
import com.kingzcheung.xime.ui.menubar.CLIPBOARD_CARD_MAX_LINES_KEY
import com.kingzcheung.xime.ui.menubar.CLIPBOARD_CLOSE_AFTER_PASTE_KEY
import com.kingzcheung.xime.ui.menubar.CLIPBOARD_PASTE_TO_TOP_KEY
import com.kingzcheung.xime.ui.menubar.clipboardCardMaxLines
import com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste

/**
 * 剪贴板面板 (用户 11-03：剪贴板的几个小菜单要有一个实体的设置页)：⋯ 菜单里的两个开关 (最近截图、
 * 上屏后自动关闭剪贴板)、分组，和原来在「剪贴板与同步」里的卡片行数、历史记录放在一页。
 * 和面板菜单是同一个值，哪边改都一样。多选、新增、添加图片、拍照识别、同步、清空未固定是对眼前记录的操作，留在菜单里。
 *
 * 用户 11-15：这页改名「剪贴板」，从设置首页直接进；验证码、敏感内容、导出导入从原「剪贴板与同步」挪来，
 * 同步本身是插件，这里只放一个跳到「剪贴板同步」的入口。设置项名字和值都没变。
 */
@Composable
fun ClipboardPanelSettingsContent(onBack: () -> Unit, onNavigateToSync: () -> Unit = {}) {
    KeyboardSettingsScaffold(
        title = "剪贴板与常用语",
        onBack = onBack,
        preview = true,
        example = com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Keyboard,
    ) { modifier ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .settingsVerticalScroll()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp + LocalKeyboardPreviewInset.current),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ClipboardPanelDisplaySettings()
            ClipboardTabOrderSettings()
            ClipboardPasteSettings()
            ClipboardHistoryLimitsSetting()
            // 下面几项原来在「剪贴板与同步」页，原样挪来。
            VerificationCodeSettings()
            ClipboardSensitiveSetting()
            SettingsSection(title = "同步", content = {
                SettingsItem(
                    icon = Icons.TwoTone.Sync,
                    title = "剪贴板同步",
                    subtitle = "扫码连接电脑，和其他手机、平板互相同步",
                    onClick = onNavigateToSync,
                    showArrow = true,
                )
            })
            ClipboardExportSetting()
            ClipboardImportSetting()
        }
    }
}

@Composable
private fun ClipboardPanelDisplaySettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE) }
    var lines by remember { mutableStateOf(clipboardCardMaxLines(prefs.getInt(CLIPBOARD_CARD_MAX_LINES_KEY, 4))) }
    var textPercent by remember { mutableStateOf(com.kingzcheung.xime.ui.menubar.clipboardCardTextPercent(
        prefs.getInt(com.kingzcheung.xime.ui.menubar.CLIPBOARD_CARD_TEXT_SIZE_KEY, 100))) }
    var imageHeight by remember { mutableStateOf(clipboardImageHeight(prefs.getString(CLIPBOARD_IMAGE_HEIGHT_KEY, null))) }
    var imageCount by remember { mutableStateOf(clipboardRecentImageCount(prefs.getInt(CLIPBOARD_RECENT_IMAGE_COUNT_KEY, 4))) }
    val images = remember(context) { ClipboardImages.getInstance(context) }
    // Same value as 启用/关闭最近截图 in the clipboard's ⋯ menu; the permission answer comes back on resume.
    val screenshotsOn by images.photoAccess.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { images.refresh() }
    SettingsSection(title = "显示", content = {
        Column(Modifier.settingsSearchAnchor("卡片显示行数").fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("卡片显示行数", style = MaterialTheme.typography.titleSmall)
            Text("每条记录最多显示几行文字", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            ScrollableRowWithHint {
                com.kingzcheung.xime.ui.menubar.CLIPBOARD_CARD_LINE_CHOICES.forEach { option ->
                    SettingsChoiceChip(
                        selected = lines == option,
                        onClick = {
                            lines = option
                            prefs.edit().putInt(CLIPBOARD_CARD_MAX_LINES_KEY, option).apply()
                        },
                        label = "$option 行",
                        modifier = Modifier.testTag("clipboard-card-lines:$option"),
                    )
                }
            }
        }
        // #497：给老人用时卡片的字太小。只放大卡片里的字，候选、按键的字不变。
        Column(Modifier.settingsSearchAnchor("卡片文字大小").fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("卡片文字大小", style = MaterialTheme.typography.titleSmall)
            Text("只改剪贴板记录里的字，候选和按键不变", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            ScrollableRowWithHint {
                com.kingzcheung.xime.ui.menubar.CLIPBOARD_CARD_TEXT_SIZE_CHOICES.forEach { option ->
                    SettingsChoiceChip(
                        selected = textPercent == option,
                        onClick = {
                            textPercent = option
                            prefs.edit().putInt(com.kingzcheung.xime.ui.menubar.CLIPBOARD_CARD_TEXT_SIZE_KEY, option).apply()
                        },
                        label = if (option == 100) "标准" else "$option%",
                        modifier = Modifier.testTag("clipboard-card-text:$option"),
                    )
                }
            }
        }
        // 用户 11-09：图片卡片太矮。固定的图片照旧只露一条。
        Column(Modifier.settingsSearchAnchor("图片高度").fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("图片高度", style = MaterialTheme.typography.titleSmall)
            Text("剪贴板里图片的显示高度：${imageHeight.caption}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            ScrollableRowWithHint {
                ClipboardImageHeight.entries.forEach { option ->
                    SettingsChoiceChip(
                        selected = imageHeight == option,
                        onClick = {
                            imageHeight = option
                            prefs.edit().putString(CLIPBOARD_IMAGE_HEIGHT_KEY, option.key).apply()
                        },
                        label = option.label,
                        modifier = Modifier.testTag("clipboard-image-height:${option.key}"),
                    )
                }
            }
        }
        // 用户 11-17：一打开剪贴板全是图片。「全部」只放最新几张，其余在「图片」里。
        Column(Modifier.settingsSearchAnchor("显示几张图片").fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("显示几张图片", style = MaterialTheme.typography.titleSmall)
            Text("「全部」里显示的图片数，截图、相册照片、复制的图各至少一张，其余在「图片」里", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            ScrollableRowWithHint {
                ClipboardRecentImageCounts.forEach { option ->
                    SettingsChoiceChip(
                        selected = imageCount == option,
                        onClick = {
                            imageCount = option
                            prefs.edit().putInt(CLIPBOARD_RECENT_IMAGE_COUNT_KEY, option).apply()
                        },
                        label = if (option == 0) "不限" else "$option 张",
                        modifier = Modifier.testTag("clipboard-image-count:$option"),
                    )
                }
            }
        }
        SettingsToggleItem(
            icon = Icons.TwoTone.PhotoLibrary,
            title = "最近截图",
            subtitle = "在剪贴板里显示最近的截图",
            checked = screenshotsOn,
            onCheckedChange = { on ->
                if (!on) images.enableRecentScreenshots(false)
                else if (images.hasPhotoAccess()) images.enableRecentScreenshots(true)
                // Same permission screen as the menu; it turns the switch on when access is granted.
                else context.startActivity(Intent(context, ImageAccessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            costItem = PerformanceCosts.Item.RECENT_SCREENSHOTS,
        )
        // 用户 11-14：不只截图，相册最近几张也要。默认关：别人用键盘时不突然露出自己的照片。
        var photosToo by remember { mutableStateOf(images.recentPhotosWanted()) }
        SettingsToggleItem(
            icon = Icons.TwoTone.PhotoLibrary,
            title = "也显示相册照片",
            subtitle = "也显示相册里最新的照片",
            checked = photosToo && screenshotsOn,
            onCheckedChange = { on ->
                photosToo = on
                images.includeRecentPhotos(on)
            },
            lockMessage = if (screenshotsOn) null else "先打开「最近截图」",
        )
    })
}

@Composable
private fun ClipboardTabOrderSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE) }
    var order by remember { mutableStateOf(readClipboardTabOrder(prefs)) }
    var hidden by remember { mutableStateOf(readHiddenClipboardTabs(prefs)) }
    val customized = order != ClipboardFilter.entries || hidden.isNotEmpty()

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in order.indices) return
        val next = order.toMutableList().apply {
            val item = removeAt(index)
            add(target, item)
        }
        order = next
        writeClipboardTabOrder(prefs, next)
    }

    SettingsSection(title = "标签显示与顺序", searchKey = "标签显示与顺序") {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "剪贴板与常用语共用此分类栏；「全部」固定显示",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (customized) {
                    TextButton(onClick = {
                        order = ClipboardFilter.entries
                        hidden = emptySet()
                        writeClipboardTabOrder(prefs, order)
                        writeHiddenClipboardTabs(prefs, hidden)
                    }) { Text("恢复默认") }
                }
            }
            order.forEachIndexed { idx, filter ->
                val isAll = filter == ClipboardFilter.ALL
                val visible = isAll || filter !in hidden
                if (idx > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (visible) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = idx > 0,
                        onClick = { move(idx, -1) },
                        modifier = Modifier.testTag("clipboard-tab-up:${filter.name}"),
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "上移${filter.label}")
                    }
                    IconButton(
                        enabled = idx < order.lastIndex,
                        onClick = { move(idx, 1) },
                        modifier = Modifier.testTag("clipboard-tab-down:${filter.name}"),
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "下移${filter.label}")
                    }
                    if (isAll) {
                        Text(
                            "常驻",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    } else {
                        Switch(
                            checked = visible,
                            colors = settingsSwitchColors(),
                            modifier = Modifier.testTag("clipboard-tab-toggle:${filter.name}"),
                            onCheckedChange = { on ->
                                val next = if (on) hidden - filter else hidden + filter
                                hidden = next
                                writeHiddenClipboardTabs(prefs, next)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardPasteSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("clipboard_board", Context.MODE_PRIVATE) }
    // Same switch as the clipboard's own ⋯ menu (same preference).
    var closeAfterPaste by remember { mutableStateOf(clipboardClosesAfterPaste(prefs)) }
    var keepBarOnDelete by remember {
        mutableStateOf(prefs.getBoolean(com.kingzcheung.xime.clipboard.CLIPBOARD_BAR_KEEP_ON_DELETE_KEY, false))
    }
    var showInBar by remember { mutableStateOf(clipboardShowsInCandidateBar(context)) }
    var splitInBar by remember { mutableStateOf(clipboardSplitsInCandidateBar(context)) }
    var favoriteCapsule by remember { mutableStateOf(favoriteTriggerCapsuleEnabled(context)) }
    var pasteToTop by remember { mutableStateOf(prefs.getBoolean(CLIPBOARD_PASTE_TO_TOP_KEY, true)) }
    SettingsSection(title = "粘贴", content = {
        SettingsToggleItem(
            icon = Icons.TwoTone.ContentPaste,
            title = "退格不删建议条",
            subtitle = "打开后：框里有字时退格或清空均保留候选栏粘贴建议条，框空后再退格才收起",
            checked = keepBarOnDelete,
            onCheckedChange = {
                keepBarOnDelete = it
                prefs.edit().putBoolean(com.kingzcheung.xime.clipboard.CLIPBOARD_BAR_KEEP_ON_DELETE_KEY, it).apply()
            },
        )
        // 用户 11-20 转来的反馈：最新复制的内容要能选不显示。默认开，和以前一样。
        SettingsToggleItem(
            icon = Icons.TwoTone.ContentPaste,
            title = "候选栏显示刚复制的内容",
            subtitle = "复制后打开键盘，候选栏先放刚复制的文字和图片；验证码不受影响",
            checked = showInBar,
            onCheckedChange = {
                showInBar = it
                prefs.edit().putBoolean(CLIPBOARD_SHOW_IN_BAR_KEY, it).apply()
            },
        )
        SettingsToggleItem(
            icon = Icons.TwoTone.Link,
            title = "候选栏拆分链接与号码",
            subtitle = "复制含网址或长数字的内容时，额外拆出单独胶囊方便点选",
            checked = splitInBar && showInBar,
            onCheckedChange = {
                splitInBar = it
                prefs.edit().putBoolean(CLIPBOARD_SPLIT_IN_BAR_KEY, it).apply()
            },
            lockMessage = if (showInBar) null else "先打开「候选栏显示刚复制的内容」",
        )
        SettingsToggleItem(
            icon = Icons.TwoTone.ContentPaste,
            title = "候选栏显示常用语替换胶囊",
            subtitle = "上屏常用语标题或触发编码后，在左侧显示替换胶囊，点击替换为正文",
            checked = favoriteCapsule,
            onCheckedChange = {
                favoriteCapsule = it
                prefs.edit().putBoolean(FAVORITE_TRIGGER_CAPSULE_KEY, it).apply()
            },
        )
        SettingsToggleItem(
            icon = Icons.TwoTone.ContentPaste,
            title = "上屏后自动关闭剪贴板",
            subtitle = "关掉后可以连续粘贴多条",
            checked = closeAfterPaste,
            onCheckedChange = {
                closeAfterPaste = it
                prefs.edit().putBoolean(CLIPBOARD_CLOSE_AFTER_PASTE_KEY, it).apply()
            },
        )
        // #299：点选上屏后这条排回最前。默认关，顺序照复制时间。
        SettingsToggleItem(
            icon = Icons.TwoTone.ContentPaste,
            title = "粘贴后移到最前",
            subtitle = "点一条记录上屏后，这条排到最前面",
            checked = pasteToTop,
            onCheckedChange = {
                pasteToTop = it
                prefs.edit().putBoolean(CLIPBOARD_PASTE_TO_TOP_KEY, it).apply()
            },
        )
    })
}
