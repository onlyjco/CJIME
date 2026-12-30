package com.kingzcheung.xime.ui.menubar

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.keyboardPanelBackground
import com.kingzcheung.xime.ui.keyboard.keyboardPhysicalMetrics
import com.kingzcheung.xime.ui.keyboard.CALIBRATED_QWERTY_PITCH_MM
import com.kingzcheung.xime.ui.settings.LayoutPreviewChoices
import com.kingzcheung.xime.ui.settings.ProfileChoiceRow

/** Language stays unchanged; layout/encoding selectors expose installed combinations. */
@Composable
fun SchemaListView(
    schemas: List<SchemaInfo>, currentSchemaId: String,
    backgroundColor: Color, accentColor: Color, keyTextColor: Color, keyBgColor: Color,
    onSelectSchema: (String) -> Unit,
    modifier: Modifier = Modifier, availableSchemas: List<SchemaInfo> = schemas,
    /** 点了布局（不是方案）：手写开着时要回到所选的键盘布局。 */
    onSelectLayout: (String) -> Unit = onSelectSchema,
) {
    val context = LocalContext.current
    val all = InputModes.available((schemas + availableSchemas).distinctBy { it.schemaId })
        .filter { it.profile.mode == InputMode.KEYBOARD }
    val current = all.firstOrNull { it.schemaId == currentSchemaId }
    val entries = all.filter { current != null && it.profile.language == current.profile.language }
    var layoutId by remember(currentSchemaId, current?.profile) { mutableStateOf(current?.profile?.layout?.id) }
    val schemes = entries.filter { entry -> layoutId?.let { InputProfileSelection.offers(entry, it, all) } == true }
    BoxWithConstraints(modifier.fillMaxWidth().keyboardPanelBackground(backgroundColor).testTag("input-profile-panel")) {
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    // Both rows share the actual content height; no independent preview/text caps
    // that leave the scheme row tiny and most of a tall panel unused.
    val (layoutHeight, schemeHeight) = with(density) {
        val schemeHeight = maxOf(48.dp,
            typography.labelSmall.lineHeight.toDp() + typography.bodyMedium.lineHeight.toDp() + 6.dp)
        val layoutLabelHeight = typography.labelLarge.lineHeight.toDp() + 4.dp
        val minimum = maxOf(schemeHeight, layoutLabelHeight + 24.dp)
        val available = if (constraints.hasBoundedHeight) maxHeight - 17.dp else minimum * 2.5f
        // Keep 60:40 except when a short panel needs the scheme's minimum touch/text height.
        val bottom = (available * .4f).coerceAtLeast(schemeHeight)
        (available - bottom).coerceAtLeast(minimum) to bottom
    }
    Column(Modifier.fillMaxWidth()
        .verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp)) {
        if (current == null) {
            Text("正在读取当前输入方式…", color = keyTextColor)
        } else {
            val menu = LayoutMenuPreferences.observe(current.profile.language)
            val layouts = menu.shown(menu.ordered(InputProfileSelection.layoutRow(entries, all)))
            val rememberedByLayout = remember(context, currentSchemaId, layouts) {
                InputModes.layoutProfiles(context, current.profile.language, layouts.map { it.id })
            }
            val switches = layouts.associate {
                it.id to InputProfileSelection.switchLayout(entries, current, it.id, all, rememberedByLayout)
            }
            LayoutPreviewChoices(layouts, current.profile.language, layoutId,
                "profile-layout-list", itemTagPrefix = "panel-layout:",
                unavailableIds = switches.filterValues { it != null && !it.keepsScheme && !it.fromMemory }.keys,
                rowHeight = layoutHeight,
                onManage = {
                    context.startActivity(Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java)
                        .putExtra(com.kingzcheung.xime.CustomLayoutActivity.EXTRA_LANGUAGE, current.profile.language.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                containerColor = keyBgColor, contentColor = keyTextColor, accentColor = accentColor) { id ->
                layoutId = id
                // 优先恢复该布局上次显式选过的方案；无记忆时尽量保持当前方案，既无记忆也无当前方案才回退并提示。
                switches[id]?.let { switch ->
                    if (!switch.keepsScheme && !switch.fromMemory) layouts.firstOrNull { it.id == id }?.let { layout ->
                        android.widget.Toast.makeText(context, InputProfileSelection.switchHint(layout, current, switch.entry),
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                    LetterLayouts.selectFor(context, switch.entry, id)
                    onSelectLayout(switch.entry.schemaId)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 2.dp), color = keyTextColor.copy(alpha = .15f))
            ProfileChoiceRow("方案", "profile-scheme-list",
                schemes.map { it.schemaId to it.schemeLabel },
                currentSchemaId, itemTagPrefix = "panel-scheme:",
                previews = schemes.associate { it.schemaId to InputProfiles.schemePreview(it.profile) },
                rowHeight = schemeHeight,
                containerColor = keyBgColor, contentColor = keyTextColor, accentColor = accentColor,
                onManage = {
                    // 设置已开着（从键盘齿轮进的、或正在设置页里打字）时，只带 NEW_TASK 的同一个 Intent
                    // 只会把旧页面拉到前面、收不到 onNewIntent，看起来就是点了没反应；和齿轮、长按菜单走同一个入口。
                    context.startActivity(com.kingzcheung.xime.service.settingsActivityIntent(context,
                        com.kingzcheung.xime.ui.settings.SettingsRoutes.Schema))
                }, onSelect = { id ->
                    InputModes.selectProfile(context, id, current.profile.language, layoutId = layoutId)
                    onSelectSchema(id)
                })
        }
    }
    }
}
