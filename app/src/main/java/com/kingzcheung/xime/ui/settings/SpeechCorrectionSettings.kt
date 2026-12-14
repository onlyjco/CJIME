package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.service.VoiceCorrections
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 语音纠错：别人提的需求，默认关(VoiceCorrections)。打开后下面出词表，每行一条。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpeechCorrectionSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bringIntoView = remember { BringIntoViewRequester() }
    var enabled by remember { mutableStateOf(SettingsPreferences.isSttCorrections(context)) }
    var rules by remember { mutableStateOf(SettingsPreferences.getSttCorrectionsText(context)) }
    Column(Modifier.fillMaxWidth().settingsSearchAnchor("语音纠错")) {
        Row(Modifier.fillMaxWidth().testTag("speech-corrections")
            .toggleable(value = enabled, role = Role.Switch,
                onValueChange = { enabled = it; SettingsPreferences.setSttCorrections(context, it) })
            .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("语音纠错与专属词", style = MaterialTheme.typography.bodyLarge)
                Text("每行一条：只写「正词」作热词并纠同音/保大小写；写「错词=正词」精准替换。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled, onCheckedChange = null, colors = settingsSwitchColors())
        }
        if (enabled) {
            val parsed = remember(rules) { VoiceCorrections.of(rules) }
            val countText = when {
                parsed.customTerms.isNotEmpty() && parsed.size > 0 ->
                    "${parsed.totalCount} 条（${parsed.customTerms.size} 个专属词，${parsed.size} 条精准替换）"
                parsed.customTerms.isNotEmpty() -> "${parsed.customTerms.size} 个专属词"
                else -> "${parsed.size} 条"
            }
            OutlinedTextField(
                value = rules,
                onValueChange = { rules = it; SettingsPreferences.setSttCorrectionsText(context, it) },
                label = { Text("纠错与专属词表") },
                placeholder = { Text("赛博棚客\nVisual Studio\n南崩=难绷\n缪斯=Muse") },
                supportingText = { Text(countText) },
                minLines = 3,
                maxLines = 10,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .bringIntoViewRequester(bringIntoView)
                    .onFocusEvent { focus ->
                        if (focus.isFocused) {
                            scope.launch {
                                delay(220)
                                bringIntoView.bringIntoView()
                            }
                        }
                    }
                    .testTag("speech-corrections-text"),
            )
        }
    }
}
