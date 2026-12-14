package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.BatterySaver
import androidx.compose.material.icons.twotone.QueryStats
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.PerformanceCosts
import com.kingzcheung.xime.settings.PerformanceProfile
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class OtherCostFacts(
    val on: Set<String>,
    val nineKey: Boolean,
    val t9Model: Boolean,
    val dictionaryWords: Int,
)

private fun readOtherCostFacts(context: Context): OtherCostFacts {
    val nineKey = PerformanceCosts.nineKey(context)
    val words = runCatching {
        val state = com.kingzcheung.xime.settings.CellDictionaryManager.store(context).read()
        state.installed.filter { it.id in state.applied }.sumOf { it.count }
    }.getOrDefault(0)
    return OtherCostFacts(
        on = PerformanceCosts.enabled(context),
        nineKey = nineKey,
        t9Model = nineKey && PerformanceCosts.t9ModelActive(context),
        dictionaryWords = words,
    )
}

/**
 * 首页「系统 › 其他设置」：界面语言、打字统计、后台防清理与当前各项开关的性能开销总计。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtherSettingsContent(onBack: () -> Unit, onNavigateToRoute: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backgroundSteps = remember {
        com.kingzcheung.xime.platform.OemBackgroundGuide.steps(
            com.kingzcheung.xime.platform.AndroidPlatform.vendor,
            com.kingzcheung.xime.platform.AndroidPlatform.rom,
        )
    }
    var costVersion by remember { mutableIntStateOf(0) }
    var shownOff by remember { mutableStateOf(emptySet<String>()) }
    val perfSettings = remember(costVersion) { PerformanceProfile.read(context) }
    val speechEnabled = remember(costVersion) { SettingsPreferences.isSttEnabled(context) }
    val voiceResident = speechEnabled && perfSettings.speechEngineIdleMinutes == 0
    val costSource = rememberPerformanceCostSource()
    val facts by produceState<OtherCostFacts?>(null, costVersion) {
        value = withContext(Dispatchers.IO) { runCatching { readOtherCostFacts(context) }.getOrNull() }
    }
    val currentLoad = facts?.let { f ->
        costSource?.let { source ->
            PerformanceCosts.load(source.device, f.on, voiceResident, f.t9Model, f.dictionaryWords)
        }
    }
    fun toggleCostItem(item: PerformanceCosts.Item, on: Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) {
                when {
                    item.nineKey && item.id.startsWith(PerformanceCosts.T9_PREFIX + "fuzzy_") -> {
                        SpellingPatches.setFuzzyT9Digits(context, on)
                        SpellingPatches.apply(context)
                    }
                    item == PerformanceCosts.Item.GLASS && !on -> {
                        PerformanceCosts.set(context, PerformanceCosts.Item.LIQUID_GLASS, false)
                        PerformanceCosts.set(context, item, false)
                    }
                    else -> PerformanceCosts.set(context, item, on)
                }
            }
            if (!on) shownOff = shownOff + item.id
            costVersion++
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("通用与系统", modifier = Modifier.settingsSearchTitleAnchor("通用与系统")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSection(title = stringResource(R.string.section_system), searchKey = "通用与系统", content = {
                AppLanguageItem()
                HorizontalDivider(
                    modifier = Modifier.padding(start = 56.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                SettingsItem(
                    icon = Icons.TwoTone.QueryStats,
                    title = "打字统计", searchKey = "打字统计",
                    subtitle = "只在本机记字数、速度和码长，不记内容",
                    onClick = { onNavigateToRoute(SettingsRoutes.TypingStats) },
                    showArrow = true
                )
            })
            backgroundSteps?.let { steps ->
                SettingsSection(title = "后台", content = {
                    SettingsItem(
                        icon = Icons.TwoTone.BatterySaver,
                        title = "防止被系统清理",
                        subtitle = steps,
                        onClick = { com.kingzcheung.xime.platform.OemBackgroundGuide.open(context) },
                        showArrow = true,
                    )
                })
            }
            val f = facts
            PerformanceCostTotalSection(
                source = costSource,
                on = f?.on.orEmpty(),
                load = currentLoad.takeIf { f != null },
                voiceResident = voiceResident,
                t9Model = f?.t9Model == true,
                dictionaryWords = f?.dictionaryWords ?: 0,
                shownOff = shownOff,
                onToggle = ::toggleCostItem,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
