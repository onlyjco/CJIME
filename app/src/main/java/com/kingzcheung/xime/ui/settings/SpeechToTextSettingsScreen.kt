package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.CloudQueue
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Memory
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material.icons.twotone.RecordVoiceOver
import androidx.compose.material.icons.twotone.Computer
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.twotone.VolumeOff
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import com.kingzcheung.xime.speech.VoiceOtherAudio
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.core.api.PluginIcon
import com.kingzcheung.xime.plugin.core.model.PluginCategory
import com.kingzcheung.xime.plugin.core.api.AsrPlugin
import com.kingzcheung.xime.plugin.core.model.PluginInfo
import com.kingzcheung.xime.plugin.core.model.TrustLevel
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.speech.AsrBackendFactory
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「屏蔽外放音」一行：右边写当前选的，点开单选框（样式同首页「界面语言」）。 */
@Composable
private fun VoiceOtherAudioItem() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(SettingsPreferences.getSttOtherAudio(context)) }
    var picking by remember { mutableStateOf(false) }
    SettingsItem(icon = Icons.AutoMirrored.TwoTone.VolumeOff, title = "屏蔽外放音",
        subtitle = "说话时压低或暂停正在放的音乐、视频", status = current.label, onClick = { picking = true })
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text("屏蔽外放音") },
        text = {
            Column {
                VoiceOtherAudio.entries.forEach { mode ->
                    val choose = {
                        picking = false
                        if (mode != current) { current = mode; SettingsPreferences.setSttOtherAudio(context, mode) }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = choose)
                        .testTag("voice-other-audio:${mode.id}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == current, onClick = choose)
                        Spacer(Modifier.width(8.dp))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (mode == current) FontWeight.Medium else FontWeight.Normal)
                    }
                }
                // 用户 11-12 转来：抖音暂停后不会接着放。接着放要播放的应用自己做，输入法替不了。
                Text("暂停播放：说完由播放的应用自己接着放，抖音等部分应用不会接着放，用它们时选「压低音量」。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text("关闭") } },
    )
}

private data class VoiceModelIdleOption(
    val id: String,
    val label: String,
    val description: String,
    val refinerMinutes: Int,
    val engineMinutes: Int,
)

private val voiceModelIdleOptions = listOf(
    VoiceModelIdleOption("1m", "闲置 1 分钟后释放", "最省内存，下次说话需重新加载模型", 1, 1),
    VoiceModelIdleOption("10m", "闲置 10 分钟后释放", "短时间连续用秒开，久不用自动省内存", 5, 10),
    VoiceModelIdleOption("30m", "闲置 30 分钟后释放", "半小时内秒开，适合经常语音输入", 5, 30),
    VoiceModelIdleOption("keep", "常驻内存不释放", "随时秒开不等待，会常驻占用约 200~300 MB 内存", 0, 0),
)

private fun voiceModelIdleLabel(engineMinutes: Int): String = when {
    engineMinutes <= 0 -> "常驻不释放"
    engineMinutes == 1 -> "1 分钟后释放"
    engineMinutes == 10 -> "10 分钟后释放"
    engineMinutes == 30 -> "30 分钟后释放"
    else -> "${engineMinutes} 分钟后释放"
}

/** 「本地模型释放时机」一行：直白说明多久后自动释放内存，不再用模糊的高中低配。 */
@Composable
private fun VoiceModelIdleReleaseItem() {
    val context = LocalContext.current
    var engineMinutes by remember { mutableStateOf(SettingsPreferences.getSttEngineIdleMinutes(context)) }
    var picking by remember { mutableStateOf(false) }
    SettingsItem(
        icon = Icons.TwoTone.Memory,
        title = "本地模型空闲释放",
        subtitle = "不用语音时自动卸载模型以释放内存，需要时按需加载",
        status = voiceModelIdleLabel(engineMinutes),
        onClick = { picking = true },
    )
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text("本地模型空闲释放") },
        text = {
            Column {
                voiceModelIdleOptions.forEach { opt ->
                    val selected = engineMinutes == opt.engineMinutes
                    val choose = {
                        picking = false
                        engineMinutes = opt.engineMinutes
                        SettingsPreferences.setSttIdleLadder(context, opt.refinerMinutes, opt.engineMinutes)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(onClick = choose)
                            .testTag("voice-idle-release:${opt.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = choose)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(
                                opt.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            )
                            Text(
                                opt.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text("关闭") } },
    )
}

@Composable
private fun SpeechModeOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "已选中",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechToTextSettingsContent(
    onBack: () -> Unit,
    onNavigateToPluginSettings: (String) -> Unit = {},
    onNavigateToSetupGuide: () -> Unit = {},
) {
    val context = LocalContext.current
    val api = com.kingzcheung.xime.speech.OnlineSpeechApi
    var stateTick by remember { mutableIntStateOf(0) }
    val pluginInstances by PluginManager.pluginInstancesFlow.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { stateTick++ }

    var saveTuningAudio by remember {
        mutableStateOf(SettingsPreferences.isSttDebugRecord(context))
    }

    val offlineSupported = remember { OfflineAsrSettings.isSupported() }
    val plugins = remember(stateTick, pluginInstances) { runCatching { ExtensionManager.getEnabledAsrPlugins(context) }.getOrDefault(emptyList()) }
    val installedAsrPlugins = remember(stateTick, pluginInstances) {
        runCatching { ExtensionManager.getPluginsByCategory(PluginCategory.ASR) }.getOrDefault(emptyList())
    }
    val pluginNames = remember(stateTick, pluginInstances) {
        runCatching { ExtensionManager.getAllInstalledPlugins().associate { it.id to it.name } }.getOrDefault(emptyMap())
    }
    val apiConfig = remember(stateTick) { api.config(context) }
    val builtinConfigured = remember(stateTick) { api.isConfigured(context) }
    val activeRoute = remember(stateTick, pluginInstances, plugins) {
        SettingsPreferences.getSttOnlinePluginId(context).takeIf { id -> plugins.any { it.first == id } }
            ?: api.BUILTIN_ID
    }
    val onlineReady = remember(stateTick, activeRoute, builtinConfigured, plugins) {
        plugins.firstOrNull { it.first == activeRoute }?.second
            ?.let { plugin -> runCatching { plugin.isConfigured() }.getOrDefault(false) }
            ?: builtinConfigured
    }
    val onlineProviderLabel = remember(stateTick, activeRoute, apiConfig, pluginNames) {
        if (activeRoute == api.BUILTIN_ID) {
            api.presets.firstOrNull { it.url == apiConfig.baseUrl }?.name ?: "自定义接口"
        } else {
            pluginNames[activeRoute] ?: activeRoute
        }
    }
    val preferOnline = remember(stateTick, activeRoute, onlineReady) {
        if (activeRoute == api.BUILTIN_ID) api.isActive(context)
        else !SettingsPreferences.isSttUseLocal(context) && onlineReady
    }

    var viewingOnline by remember { mutableStateOf(preferOnline || !offlineSupported) }
    var needOnlineKeyHint by remember { mutableStateOf(false) }
    var pendingEnableOnline by remember { mutableStateOf(false) }
    val showOnlinePanel = preferOnline || viewingOnline || !offlineSupported

    fun refreshSpeechEngineState() {
        val nextPlugins = runCatching { ExtensionManager.getEnabledAsrPlugins(context) }.getOrDefault(emptyList())
        val nextRoute = SettingsPreferences.getSttOnlinePluginId(context)
            .takeIf { id -> nextPlugins.any { it.first == id } }
            ?: api.BUILTIN_ID
        val nextReady = nextPlugins.firstOrNull { it.first == nextRoute }?.second
            ?.let { plugin -> runCatching { plugin.isConfigured() }.getOrDefault(false) }
            ?: api.isConfigured(context)
        if (pendingEnableOnline && nextReady) {
            SettingsPreferences.setSttOnlinePluginId(context, nextRoute)
            SettingsPreferences.setSttUseLocal(context, false)
            pendingEnableOnline = false
            needOnlineKeyHint = false
        }
        stateTick++
    }

    val speechTabs = remember { listOf("语音识别", "悬浮语音键盘") }
    val floatingTabAnchors = remember {
        setOf(
            "悬浮语音小键盘",
            "按住说话松手自动发送",
            "长按录音时上下滑发送 / 取消",
            "反转上下滑发送 / 取消方向",
            "单钮球不显示轮廓",
            "闲置自动半透明",
            "单钮球四向滑动",
            "换行发送键自定义",
            "语音悬浮窗自定义皮肤",
        )
    }
    val onlineTabAnchors = remember {
        setOf(
            "在线语音",
            "口语顺滑（去口水词）",
            "在线语音使用个人热词",
            "结合已输入内容优化识别",
        )
    }
    var selectedTab by rememberSaveable {
        val reqKeys = SettingsSearchFocus.request?.keys.orEmpty()
        mutableIntStateOf(if (reqKeys.any { it in floatingTabAnchors }) 1 else 0)
    }
    val pendingSearchRequest = SettingsSearchFocus.request
    LaunchedEffect(pendingSearchRequest) {
        val keys = pendingSearchRequest?.keys.orEmpty()
        when {
            keys.any { it in floatingTabAnchors } -> selectedTab = 1
            keys.any { it in onlineTabAnchors } -> {
                selectedTab = 0
                viewingOnline = true
            }
        }
    }

    KeyboardSettingsScaffold(
        title = "语音输入",
        onBack = onBack,
        preview = true,
    ) { scaffoldModifier ->
        Column(modifier = scaffoldModifier.fillMaxSize()) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTab, matchContentSize = true),
                        color = MaterialTheme.colorScheme.primary,
                        height = 3.dp,
                    )
                },
            ) {
                speechTabs.forEachIndexed { idx, label ->
                    val selected = selectedTab == idx
                    Tab(
                        selected = selected,
                        onClick = { selectedTab = idx },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = {
                            Text(
                                text = label,
                                maxLines = 1,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        },
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .settingsVerticalScroll()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp + LocalKeyboardPreviewInset.current),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                if (selectedTab == 1) {
                    FloatingVoicePadSettingsSection()
                } else {
                    SettingsSection(title = "识别方式", searchKey = "识别方式") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (offlineSupported) {
                            SpeechModeOptionCard(
                                icon = Icons.TwoTone.Memory,
                                title = "本地离线",
                                subtitle = "本机模型直接识别，无需联网",
                                selected = !showOnlinePanel,
                                tag = "speech-mode-offline",
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = {
                                    viewingOnline = false
                                    pendingEnableOnline = false
                                    needOnlineKeyHint = false
                                    SettingsPreferences.setSttUseLocal(context, true)
                                    stateTick++
                                },
                            )
                        }
                        SpeechModeOptionCard(
                            icon = Icons.TwoTone.CloudQueue,
                            title = "在线优先",
                            subtitle = when {
                                onlineReady -> "$onlineProviderLabel，失败回退本地"
                                installedAsrPlugins.isNotEmpty() -> "请选择语音插件或填写 API 密钥"
                                else -> "需先填写 API 密钥"
                            },
                            selected = showOnlinePanel,
                            tag = "speech-mode-online",
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = {
                                viewingOnline = true
                                if (onlineReady) {
                                    pendingEnableOnline = false
                                    needOnlineKeyHint = false
                                    SettingsPreferences.setSttOnlinePluginId(context, activeRoute)
                                    SettingsPreferences.setSttUseLocal(context, false)
                                    stateTick++
                                } else {
                                    pendingEnableOnline = true
                                    needOnlineKeyHint = true
                                }
                            },
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("speech-mode-summary"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (preferOnline) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (preferOnline) {
                                    "当前使用：在线语音（$onlineProviderLabel），识别失败时自动回退本地模型"
                                } else {
                                    "当前使用：本地离线识别（无需联网）"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (needOnlineKeyHint && !onlineReady) {
                                Text(
                                    text = if (installedAsrPlugins.isNotEmpty()) {
                                        "请在下方选择语音插件，或切到内置接口并填写 API 密钥，就绪后自动切到「在线优先」。"
                                    } else {
                                        "请先在下方填写 API 密钥或完成语音插件配置，填好后自动切到「在线优先」。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            if (showOnlinePanel) {
                OnlineSpeechApiSection(
                    preferOnlineOverride = preferOnline,
                    showPreferToggle = false,
                    sectionTitle = if (preferOnline) "在线语音（当前使用）" else "在线语音接口配置",
                    showNeedKeyHint = needOnlineKeyHint && !onlineReady,
                    onOpenPluginSettings = onNavigateToPluginSettings,
                    onStateChanged = ::refreshSpeechEngineState,
                )
            } else if (offlineSupported) {
                OfflineAsrSettings.ModelSection()
                SettingsSection(title = "本地模型内存管理") {
                    VoiceModelIdleReleaseItem()
                }
            }

            SettingsSection(title = "纠错") { SpeechCorrectionSettings() }

            SettingsSection(title = "语音输入") {
                // 屏蔽外放音：用户 11-04 要的，选项照他的截图，默认不屏蔽（VoiceAudioFocus）。
                VoiceOtherAudioItem()
                var pillResume by remember { mutableStateOf(SettingsPreferences.isSttPillResume(context)) }
                var pillResumeUnlimited by remember { mutableStateOf(SettingsPreferences.isSttPillResumeUnlimited(context)) }
                SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver, title = "连续语音",
                    subtitle = "保持键盘展开，发完消息或短暂切出再回到同一应用时自动接着听",
                    checked = pillResume, onCheckedChange = { pillResume = it; SettingsPreferences.setSttPillResume(context, it) })
                if (pillResume) {
                    SettingsToggleItem(
                        icon = Icons.TwoTone.RecordVoiceOver,
                        title = "锁屏与长时间后保持连续语音",
                        subtitle = "不限制 10 分钟与同一应用，锁屏解锁或后台重启后唤起键盘即自动续听，直到手动点停麦（密码框与通话中仍保护不开麦）",
                        checked = pillResumeUnlimited,
                        onCheckedChange = {
                            pillResumeUnlimited = it
                            SettingsPreferences.setSttPillResumeUnlimited(context, it)
                        },
                    )
                }
                // #309：骑车等手不方便时戴蓝牙耳机说话。默认关，用手机麦克风。
                var bluetoothMic by remember { mutableStateOf(SettingsPreferences.isSttBluetoothMic(context)) }
                SettingsToggleItem(icon = Icons.TwoTone.RecordVoiceOver, title = "用蓝牙耳机的麦克风",
                    subtitle = "连着蓝牙耳机时用耳机收音；说话时耳机里的音乐会暂时变成通话音质",
                    checked = bluetoothMic, onCheckedChange = { bluetoothMic = it; SettingsPreferences.setSttBluetoothMic(context, it) })
                // 隔空输入（用户 11-02 要的，参照微信）：默认关；走剪贴板同步已配对的电脑。
                var remoteTyping by remember { mutableStateOf(SettingsPreferences.isSttRemoteTyping(context)) }
                val computers = com.kingzcheung.xime.clipboard.sync.WindowsDevices.saved.value
                SettingsToggleItem(icon = Icons.TwoTone.Computer, title = "隔空输入",
                    subtitle = if (computers.isEmpty()) "说的话发到电脑上，需先在「剪贴板同步」连上电脑"
                        else "说的话发到电脑上，不在手机上屏",
                    subtitleJumps = if (computers.isEmpty()) listOf("剪贴板同步") else emptyList(),
                    checked = remoteTyping, onCheckedChange = { remoteTyping = it; SettingsPreferences.setSttRemoteTyping(context, it) })
            }

            SettingsSection(title = "语音标点") { SpeechPunctuationSettings() }

            SettingsSection(title = "数字") { SpeechNumberSettings() }

            if (offlineSupported && (com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG)) {
                SettingsSection(title = "本地识别") {
                    Column(Modifier.settingsSearchAnchor("保存语音调优录音").fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "保存语音调优录音",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = saveTuningAudio,
                                onCheckedChange = {
                                    saveTuningAudio = it
                                    SettingsPreferences.setSttDebugRecord(context, it)
                                },
                            )
                        }
                        Text(
                            text = "录音只存在本机，用来改进断句和模型；最多留 300 段或 500 MB，不会上传。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
                }
            Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

/**
 * 内置在线语音：接口地址、密钥、模型直接填在这里，一个测试按钮和接口状态，不用装插件。
 * 密钥只存本机、不进备份。切到「在线优先」后说话先走在线，失败时这段改用本地模型。
 */
@Composable
internal fun OnlineSpeechApiSection(
    preferOnlineOverride: Boolean? = null,
    showPreferToggle: Boolean = true,
    sectionTitle: String = "在线语音",
    showNeedKeyHint: Boolean = false,
    onOpenPluginSettings: ((String) -> Unit)? = null,
    onStateChanged: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = com.kingzcheung.xime.speech.OnlineSpeechApi
    val saved = remember { api.config(context) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var apiKey by remember { mutableStateOf(saved.apiKey) }
    var model by remember { mutableStateOf(saved.model) }
    var appId by remember { mutableStateOf(saved.appId) }
    var bodyTemplate by remember { mutableStateOf(saved.bodyTemplate) }
    var textPath by remember { mutableStateOf(saved.textPath) }
    var enableDdc by remember { mutableStateOf(saved.enableDdc) }
    var useHotwords by remember { mutableStateOf(saved.useHotwords) }
    var useDialogContext by remember { mutableStateOf(saved.useDialogContext) }
    var expanded by remember { mutableStateOf(saved.bodyTemplate.isNotBlank() || api.presets.none { it.url == saved.baseUrl && it.model == saved.model }) }
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(api.presets.none { it.url == saved.baseUrl }) }
    var status by remember { mutableStateOf(api.status(context)) }
    var testing by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(api.isConfigured(context)) }
    // 已安装的语音插件（含市场刚装完默认未启用的）：装了就展示在顶部，点一下即可启用并切换。
    var tick by remember { mutableStateOf(0) }
    val pluginInstances by PluginManager.pluginInstancesFlow.collectAsState()
    var switching by remember { mutableStateOf(false) }
    var pendingTrustPlugin by remember { mutableStateOf<PluginInfo?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val installedAsrPlugins = remember(tick, pluginInstances) {
        runCatching { ExtensionManager.getPluginsByCategory(PluginCategory.ASR) }.getOrDefault(emptyList())
    }
    val plugins = remember(tick, pluginInstances) {
        runCatching { ExtensionManager.getEnabledAsrPlugins(context) }.getOrDefault(emptyList())
    }
    val pluginNames = remember(tick, pluginInstances) {
        runCatching { ExtensionManager.getAllInstalledPlugins().associate { it.id to it.name } }.getOrDefault(emptyMap())
    }
    var route by remember(tick, pluginInstances, plugins) {
        mutableStateOf(SettingsPreferences.getSttOnlinePluginId(context).takeIf { id -> plugins.any { it.first == id } }
            ?: api.BUILTIN_ID)
    }
    fun routeReady(id: String): Boolean = plugins.firstOrNull { it.first == id }?.second
        ?.let { plugin -> runCatching { plugin.isConfigured() }.getOrDefault(false) } ?: configured
    var preferOnlineState by remember(tick, pluginInstances, route, configured) {
        mutableStateOf(if (route == api.BUILTIN_ID) api.isActive(context)
            else !SettingsPreferences.isSttUseLocal(context) && routeReady(route))
    }
    val effectivePreferOnline = preferOnlineOverride ?: preferOnlineState
    fun save() {
        api.save(
            context,
            com.kingzcheung.xime.speech.OnlineSpeechApi.Config(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                appId = appId,
                bodyTemplate = bodyTemplate,
                textPath = textPath,
                enableDdc = enableDdc,
                useHotwords = useHotwords,
                useDialogContext = useDialogContext,
            ),
        )
        status = api.status(context)
        configured = api.isConfigured(context)
        if (route == api.BUILTIN_ID && !configured && effectivePreferOnline) {
            preferOnlineState = false
            SettingsPreferences.setSttUseLocal(context, true)
        }
        onStateChanged?.invoke()
    }
    fun chooseBuiltin() {
        if (switching) return
        switching = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    installedAsrPlugins.forEach { other ->
                        if (SettingsPreferences.isPluginEnabled(context, other.id)) {
                            SettingsPreferences.setPluginEnabled(context, other.id, false)
                        }
                        PluginManager.unloadPlugin(other.id)
                    }
                    SettingsPreferences.setSttOnlinePluginId(context, api.BUILTIN_ID)
                }
                route = api.BUILTIN_ID
                if (!configured && effectivePreferOnline) {
                    preferOnlineState = false
                    SettingsPreferences.setSttUseLocal(context, true)
                }
                tick++
                onStateChanged?.invoke()
            } finally {
                switching = false
            }
        }
    }
    fun activatePlugin(pluginInfo: PluginInfo) {
        if (switching) return
        switching = true
        scope.launch {
            try {
                val launched = withContext(Dispatchers.IO) {
                    installedAsrPlugins.filter { it.id != pluginInfo.id }.forEach { other ->
                        if (SettingsPreferences.isPluginEnabled(context, other.id)) {
                            SettingsPreferences.setPluginEnabled(context, other.id, false)
                        }
                        PluginManager.unloadPlugin(other.id)
                    }
                    SettingsPreferences.setPluginEnabled(context, pluginInfo.id, true)
                    PluginManager.launchPlugin(pluginInfo.id)
                    ExtensionManager.getEnabledAsrPlugins(context).firstOrNull { it.first == pluginInfo.id }?.second
                }
                if (launched == null) {
                    withContext(Dispatchers.IO) {
                        SettingsPreferences.setPluginEnabled(context, pluginInfo.id, false)
                        PluginManager.unloadPlugin(pluginInfo.id)
                    }
                    com.kingzcheung.xime.ui.i18n.UiToast.makeText(
                        context,
                        "插件「${pluginInfo.name.ifBlank { pluginInfo.id }}」未能启动，请在插件管理中检查状态",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    route = pluginInfo.id
                    SettingsPreferences.setSttOnlinePluginId(context, pluginInfo.id)
                    val ready = runCatching { launched.isConfigured() }.getOrDefault(false)
                    if (!ready && effectivePreferOnline) {
                        preferOnlineState = false
                        SettingsPreferences.setSttUseLocal(context, true)
                    }
                }
                tick++
                onStateChanged?.invoke()
            } finally {
                switching = false
            }
        }
    }
    fun selectPlugin(pluginInfo: PluginInfo) {
        val compatible = runCatching { PluginManager.isPluginHostCompatible(pluginInfo) }.getOrDefault(true)
        if (!compatible) {
            com.kingzcheung.xime.ui.i18n.UiToast.makeText(
                context,
                "该插件不支持当前版本，已跳过加载",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val enabledNow = runCatching { SettingsPreferences.isPluginEnabled(context, pluginInfo.id) }.getOrDefault(false)
        if (pluginInfo.trustLevel != TrustLevel.TRUSTED && !enabledNow) {
            pendingTrustPlugin = pluginInfo
        } else {
            activatePlugin(pluginInfo)
        }
    }
    pendingTrustPlugin?.let { info ->
        PluginTrustConfirmDialog(
            extension = info,
            onConfirm = {
                pendingTrustPlugin = null
                activatePlugin(info)
            },
            onDismiss = { pendingTrustPlugin = null },
        )
    }
    // 火山引擎(豆包)：密钥一栏是 API Key 或 Access Token，模型一栏是资源 ID，旧版鉴权多一栏 App ID。
    val volcengine = com.kingzcheung.xime.speech.VolcengineSpeechApi.isVolcengine(baseUrl)
    SettingsSection(title = sectionTitle, searchKey = "在线语音") {
        // 装了语音插件就把线路切换放最顶部，进页即可直接点选，不必先滑过 API 密钥框。
        if (installedAsrPlugins.isNotEmpty()) {
            installedAsrPlugins.forEach { info ->
                val id = info.id
                val compatible = runCatching { PluginManager.isPluginHostCompatible(info) }.getOrDefault(true)
                val enabledNow = runCatching { SettingsPreferences.isPluginEnabled(context, id) }.getOrDefault(false)
                val chosen = id == route
                val displayName = info.name.ifBlank { pluginNames[id] ?: id }
                SettingsItem(
                    icon = Icons.TwoTone.GraphicEq,
                    title = displayName,
                    subtitle = when {
                        !compatible -> "与当前版本不兼容，已跳过加载"
                        !chosen && !enabledNow -> "点一下启用并改用这个插件"
                        !chosen -> "点一下改用这个插件"
                        routeReady(id) -> "在线语音用这个插件"
                        else -> "先在「扩展 › 插件」里这个插件的页面填好接口"
                    },
                    subtitleJumps = if (compatible && chosen && !routeReady(id)) listOf("扩展 › 插件") else emptyList(),
                    status = when {
                        !compatible -> "不兼容"
                        chosen && effectivePreferOnline -> "正在用"
                        chosen -> "已选线路（当前离线）"
                        !enabledNow -> "未启用"
                        else -> null
                    },
                    statusTone = when {
                        !compatible -> SettingsStatusTone.WARNING
                        chosen && effectivePreferOnline -> SettingsStatusTone.OK
                        else -> SettingsStatusTone.NEUTRAL
                    },
                    onClick = { if (!chosen || !enabledNow) selectPlugin(info) },
                )
            }
            val builtinChosen = route == api.BUILTIN_ID
            SettingsItem(
                icon = Icons.TwoTone.GraphicEq,
                title = "内置接口（API 密钥）",
                subtitle = if (builtinChosen) "使用下方填写的接口地址和 API 密钥" else "点一下切回内置 API 密钥接口",
                status = when {
                    builtinChosen && effectivePreferOnline -> "正在用"
                    builtinChosen -> "已选线路（当前离线）"
                    else -> null
                },
                statusTone = if (builtinChosen && effectivePreferOnline) SettingsStatusTone.OK else SettingsStatusTone.NEUTRAL,
                onClick = { if (!builtinChosen) chooseBuiltin() },
            )
            if (route != api.BUILTIN_ID && onOpenPluginSettings != null) {
                val selectedPluginName = pluginNames[route] ?: route
                SettingsItem(
                    icon = Icons.TwoTone.GraphicEq,
                    title = "${selectedPluginName}参数设置",
                    subtitle = "前往插件页调整识别模式、杂音过滤或重置设备等专属选项",
                    onClick = { onOpenPluginSettings(route) },
                )
            }
            if (route == api.BUILTIN_ID) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
        }
        if (route == api.BUILTIN_ID) Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showNeedKeyHint) {
                Text(
                    text = "请先填写 API 密钥（填好后将自动启用在线优先）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { menu = true }, enabled = !testing) {
                    Text(if (custom) "自定义接口" else api.presets.firstOrNull { it.url == baseUrl }?.name ?: "自定义接口")
                }
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    api.presets.forEach { preset ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                            if (baseUrl != preset.url) { apiKey = ""; appId = "" }
                            baseUrl = preset.url; model = preset.model; bodyTemplate = ""; textPath = ""
                            custom = false; expanded = false; menu = false; save()
                        })
                    }
                    androidx.compose.material3.DropdownMenuItem(text = { Text("自定义接口") }, onClick = {
                        custom = true; expanded = true; menu = false
                    })
                }
            }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起接口配置" else "修改接口配置") }
            if (expanded) androidx.compose.material3.OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it; save() },
                label = { Text("接口地址") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("speech-api-url"))
            if (volcengine && (expanded || appId.isNotBlank())) androidx.compose.material3.OutlinedTextField(value = appId, onValueChange = { appId = it; save() },
                label = { Text("App ID") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("speech-api-app-id"))
            androidx.compose.material3.OutlinedTextField(value = apiKey, onValueChange = { apiKey = it; save() },
                label = { Text(if (!volcengine) "API 密钥" else if (appId.isBlank()) "API Key" else "Access Token") }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("speech-api-key"))
            if (expanded) androidx.compose.material3.OutlinedTextField(value = model, onValueChange = { model = it; save() },
                label = { Text(if (volcengine) "资源 ID" else "模型") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("speech-api-model"))
            if (expanded && !volcengine) {
                androidx.compose.material3.OutlinedTextField(value = bodyTemplate, onValueChange = { bodyTemplate = it; save() },
                    label = { Text("自定义 POST 请求体（可选）") }, supportingText = { Text("留空沿用服务商格式。自定义时填完整地址，JSON 可用 {{audio}}、{{model}} 和 {{language}} 作为字符串值。") },
                    modifier = Modifier.fillMaxWidth())
                if (bodyTemplate.isNotBlank()) androidx.compose.material3.OutlinedTextField(value = textPath, onValueChange = { textPath = it; save() },
                    label = { Text("响应文字路径（可选）") }, placeholder = { Text("例如 data.text") }, modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("状态：$status", style = MaterialTheme.typography.bodyMedium,
                    color = if (status.startsWith("可用")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testTag("speech-api-status"))
                androidx.compose.material3.OutlinedButton(enabled = !testing && configured, onClick = {
                    save(); testing = true; status = "测试中…"
                    scope.launch {
                        status = withContext(Dispatchers.IO) { api.test(context) }
                        testing = false
                    }
                }, modifier = Modifier.testTag("speech-api-test")) { Text("检测连接") }
            }
            Text(if (volcengine) "新版填 API Key。旧版在接口配置里填写 App ID 和 Access Token。" else "密钥仅保存在本机、不进入备份。检测连接会向所选服务发送一秒测试静音。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val sendsOnlineContext = route == api.BUILTIN_ID &&
            bodyTemplate.isBlank() &&
            !api.isDeepSeekAsr(baseUrl) &&
            !api.isTokenHub(baseUrl) &&
            (!volcengine || com.kingzcheung.xime.speech.VolcengineSpeechApi.isOfficialHost(baseUrl))
        if (route == api.BUILTIN_ID && volcengine) {
            SettingsToggleItem(
                icon = Icons.TwoTone.GraphicEq,
                title = "口语顺滑（去口水词）",
                subtitle = "清理「嗯、啊、那个」等口水词并顺滑口误；需要逐字听写时关闭",
                checked = enableDdc,
                onCheckedChange = { enableDdc = it; save() },
            )
        }
        if (sendsOnlineContext) {
            SettingsToggleItem(
                icon = Icons.TwoTone.GraphicEq,
                title = "在线语音使用个人热词",
                subtitle = "向火山官方接口或兼容转录接口随请求附带少量常用专名与纠错词（无痕与密码框自动关闭）",
                checked = useHotwords,
                onCheckedChange = { useHotwords = it; save() },
            )
            SettingsToggleItem(
                icon = Icons.TwoTone.GraphicEq,
                title = "结合已输入内容优化识别",
                subtitle = "说话时把光标前最近一句话（最多 64 字）发给在线语音作语境参考，提高同音词准确度；密码框与无痕模式自动停用",
                checked = useDialogContext,
                onCheckedChange = { useDialogContext = it; save() },
            )
        }
        if (showPreferToggle && routeReady(route)) SettingsToggleItem(icon = Icons.TwoTone.GraphicEq, title = "优先使用在线语音",
            subtitle = "在线识别失败时改用本地模型",
            checked = effectivePreferOnline, onCheckedChange = {
                preferOnlineState = it
                if (it) SettingsPreferences.setSttOnlinePluginId(context, route)
                SettingsPreferences.setSttUseLocal(context, !it)
                onStateChanged?.invoke()
            })
    }
}

private enum class VoicePadSkinSlot(
    val label: String,
    val bgLabel: String,
    val fgLabel: String,
    val cropTarget: SkinCropTarget,
    val isOrb: Boolean = false,
) {
    BAR_CARD("卡片背景", "卡片底色", "顶栏图标色", SkinCropTarget.VOICE_BAR_BG),
    BAR_DELETE("删除键", "删除键底色", "删除图标色", SkinCropTarget.VOICE_BAR_KEY),
    BAR_MIC("语音键", "语音键底色", "语音图标色", SkinCropTarget.VOICE_BAR_KEY),
    BAR_SEND("发送键", "发送键底色", "发送文字色", SkinCropTarget.VOICE_BAR_KEY),
    ORB("单钮语音球", "语音球底色", "图标角标色", SkinCropTarget.VOICE_ORB, isOrb = true),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingVoicePadSettingsSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val revision = com.kingzcheung.xime.settings.FloatingVoicePadPreferences.revision
    var config by remember(context, revision) {
        mutableStateOf(com.kingzcheung.xime.settings.FloatingVoicePadPreferences.read(context))
    }
    var pickingDirection by remember { mutableStateOf<com.kingzcheung.xime.settings.FloatingVoiceOrbDirection?>(null) }
    var pickingBarEnterTrigger by remember { mutableStateOf<com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger?>(null) }
    // 形态专属设置标签：0=悬浮语音条, 1=单钮语音球（语音条与单钮球各自独有配置跟标签走，全局设置始终展示）
    val orbOnlyAnchors = remember { setOf("单钮球不显示轮廓", "闲置自动半透明", "单钮球四向滑动") }
    val barOnlyAnchors = remember { setOf("换行发送键自定义") }
    var detailTab by remember {
        val reqKeys = SettingsSearchFocus.request?.keys.orEmpty()
        mutableIntStateOf(
            when {
                reqKeys.any { it in orbOnlyAnchors } -> 1
                reqKeys.any { it in barOnlyAnchors } -> 0
                config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB -> 1
                else -> 0
            },
        )
    }
    LaunchedEffect(config.style) {
        val reqKeys = SettingsSearchFocus.request?.keys.orEmpty()
        if (reqKeys.none { it in orbOnlyAnchors || it in barOnlyAnchors }) {
            detailTab = if (config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB) 1 else 0
        }
    }
    val pendingDetailSearch = SettingsSearchFocus.request
    LaunchedEffect(pendingDetailSearch) {
        val keys = pendingDetailSearch?.keys.orEmpty()
        when {
            keys.any { it in orbOnlyAnchors } -> detailTab = 1
            keys.any { it in barOnlyAnchors } -> detailTab = 0
        }
    }
    var selectedBarSlot by remember { mutableStateOf(VoicePadSkinSlot.BAR_CARD) }
    val activeSkinSlot = if (detailTab == 1) VoicePadSkinSlot.ORB else selectedBarSlot
    // Pair(slot, isBg)
    var pickingColorTarget by remember { mutableStateOf<Pair<VoicePadSkinSlot, Boolean>?>(null) }

    // 皮肤裁剪编辑器状态（语音条 4 槽位 + 单钮球共用）
    var pendingPickSlot by remember { mutableStateOf<VoicePadSkinSlot?>(null) }
    var editingSkinSlot by remember { mutableStateOf<VoicePadSkinSlot?>(null) }
    var editingSkinBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var editingSkinAnimatedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var editingSkinAnimatedFile by remember { mutableStateOf<String?>(null) }
    var editingSkinInitialCrop by remember { mutableStateOf<com.kingzcheung.xime.settings.StudioImageCropTransform?>(null) }
    var savingSkin by remember { mutableStateOf(false) }

    fun readSlotSkin(cfg: com.kingzcheung.xime.settings.FloatingVoicePadConfig, slot: VoicePadSkinSlot): com.kingzcheung.xime.settings.VoicePadSlotSkin =
        when (slot) {
            VoicePadSkinSlot.BAR_CARD -> cfg.barCardSkin
            VoicePadSkinSlot.BAR_DELETE -> cfg.barDeleteSkin
            VoicePadSkinSlot.BAR_MIC -> cfg.barMicSkin
            VoicePadSkinSlot.BAR_SEND -> cfg.barSendSkin
            VoicePadSkinSlot.ORB -> com.kingzcheung.xime.settings.VoicePadSlotSkin(
                bgArgb = cfg.orbSkinBgArgb,
                fgArgb = cfg.orbSkinFgArgb,
                imageFile = cfg.orbSkinImageFile,
                imageCrop = cfg.orbSkinImageCrop,
                imageAlpha = cfg.orbSkinImageAlpha,
            )
        }

    fun writeSlotSkin(
        cfg: com.kingzcheung.xime.settings.FloatingVoicePadConfig,
        slot: VoicePadSkinSlot,
        skin: com.kingzcheung.xime.settings.VoicePadSlotSkin,
    ): com.kingzcheung.xime.settings.FloatingVoicePadConfig = when (slot) {
        VoicePadSkinSlot.BAR_CARD -> cfg.copy(barCardSkin = skin)
        VoicePadSkinSlot.BAR_DELETE -> cfg.copy(barDeleteSkin = skin)
        VoicePadSkinSlot.BAR_MIC -> cfg.copy(barMicSkin = skin)
        VoicePadSkinSlot.BAR_SEND -> cfg.copy(barSendSkin = skin)
        VoicePadSkinSlot.ORB -> cfg.copy(
            orbSkinBgArgb = skin.bgArgb,
            orbSkinFgArgb = skin.fgArgb,
            orbSkinImageFile = skin.imageFile,
            orbSkinImageCrop = skin.imageCrop,
            orbSkinImageAlpha = skin.imageAlpha,
        )
    }

    fun slotAspectRatio(cfg: com.kingzcheung.xime.settings.FloatingVoicePadConfig, slot: VoicePadSkinSlot): Float {
        if (slot.isOrb) return 1.0f
        val cardW = cfg.barWidthDp.coerceAtLeast(180f)
        val cardH = cfg.barHeightDp.coerceAtLeast(80f)
        if (slot == VoicePadSkinSlot.BAR_CARD) return (cardW / cardH).coerceIn(1.3f, 3.8f)
        val topBarH = (cardH * 0.40f).coerceIn(38f, 64f)
        val keyRowH = (cardH - topBarH - 14f).coerceAtLeast(32f)
        val rowInnerW = (cardW - 16f - 12f).coerceAtLeast(120f)
        val keyW = if (slot == VoicePadSkinSlot.BAR_MIC) rowInnerW * 0.50f else rowInnerW * 0.25f
        return (keyW / keyRowH).coerceIn(0.6f, 3.6f)
    }

    fun closeSkinEditor() {
        editingSkinBmp?.recycle()
        editingSkinBmp = null
        editingSkinSlot = null
        editingSkinAnimatedUri = null
        editingSkinAnimatedFile = null
        editingSkinInitialCrop = null
    }

    val skinPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val slot = pendingPickSlot ?: activeSkinSlot
        pendingPickSlot = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val isAnim = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedUri(context, uri) != null
            }
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(context, uri)
            }
            res.onSuccess { bmp ->
                editingSkinBmp?.recycle()
                editingSkinSlot = slot
                editingSkinBmp = bmp
                editingSkinAnimatedUri = if (isAnim) uri else null
                editingSkinAnimatedFile = null
                editingSkinInitialCrop = null
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取图片失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchReAdjustSkin(slot: VoicePadSkinSlot, fileName: String) {
        val currentCrop = readSlotSkin(config, slot).imageCrop
        scope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val f = com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, fileName)
                    ?: return@withContext Result.failure<android.graphics.Bitmap>(IllegalStateException("动图文件不存在"))
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(f)
            }
            res.onSuccess { bmp ->
                editingSkinBmp?.recycle()
                editingSkinSlot = slot
                editingSkinBmp = bmp
                editingSkinAnimatedUri = null
                editingSkinAnimatedFile = fileName
                editingSkinInitialCrop = currentCrop
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取动图失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun updateConfig(transform: com.kingzcheung.xime.settings.FloatingVoicePadConfig.() -> com.kingzcheung.xime.settings.FloatingVoicePadConfig) {
        config = com.kingzcheung.xime.settings.FloatingVoicePadPreferences.update(context, transform)
    }

    SettingsSection(title = "悬浮语音小键盘", searchKey = "悬浮语音小键盘") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "在键盘更多菜单或工具栏点击「语音小键盘」即可打开，卡片外区域完全穿透游戏画面；拖动底部小横条移动位置，长按底部小横条即可调出缩放与透明度调节条。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SpeechModeOptionCard(
                    icon = com.kingzcheung.xime.keyboard.VoicePadIcon,
                    title = "悬浮语音条",
                    subtitle = "语音、删除、发送三键齐全，支持独立皮肤与常用语",
                    selected = config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.BAR,
                    tag = "voice-pad-style-bar",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        detailTab = 0
                        updateConfig { copy(style = com.kingzcheung.xime.settings.FloatingVoicePadStyle.BAR) }
                    },
                )
                SpeechModeOptionCard(
                    icon = com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon,
                    title = "单钮语音球",
                    subtitle = "极简圆钮加底部小把手，支持四向滑动与独立皮肤",
                    selected = config.style == com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB,
                    tag = "voice-pad-style-orb",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        detailTab = 1
                        updateConfig { copy(style = com.kingzcheung.xime.settings.FloatingVoicePadStyle.ORB) }
                    },
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        SettingsToggleItem(
            icon = com.kingzcheung.xime.keyboard.VoicePadIcon,
            title = "按住说话松手自动发送",
            subtitle = "按住说话松手后自动触发发送（与「长按上下滑发送 / 取消」互斥）",
            checked = config.releaseAutoSend,
            onCheckedChange = { checked ->
                var notice: String? = null
                updateConfig {
                    val (next, msg) = withReleaseAutoSend(checked)
                    notice = msg
                    next
                }
                notice?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
            },
        )

        SettingsToggleItem(
            icon = Icons.Outlined.SwapVert,
            title = "长按录音时上下滑发送 / 取消",
            subtitle = if (config.holdSwipeSendCancel) {
                if (config.holdSwipeReverse) "当前：下滑发送、上滑取消、停中间松手仅上屏（与松手自动发送互斥）"
                else "当前：上滑发送、下滑取消、停中间松手仅上屏（与松手自动发送互斥）"
            } else {
                "开启后按住说话可上滑直接发送、下滑取消，松手默认仅上屏（自动关闭松手自动发送）"
            },
            checked = config.holdSwipeSendCancel,
            onCheckedChange = { checked ->
                var notice: String? = null
                updateConfig {
                    val (next, msg) = withHoldSwipeSendCancel(checked)
                    notice = msg
                    next
                }
                notice?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
            },
        )

        if (config.holdSwipeSendCancel) {
            SettingsToggleItem(
                icon = Icons.Outlined.SwapVert,
                title = "反转上下滑发送 / 取消方向",
                subtitle = if (config.holdSwipeReverse) "已反转：下滑触发发送，上滑触发取消" else "默认：上滑触发发送，下滑触发取消",
                checked = config.holdSwipeReverse,
                onCheckedChange = { checked -> updateConfig { copy(holdSwipeReverse = checked) } },
            )
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        if (detailTab == 1) {
            SettingsToggleItem(
                icon = com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon,
                title = "单钮球不显示轮廓",
                subtitle = "隐藏单钮语音球最外层的圆形边框描边，适合透明贴图或极简风格",
                checked = config.orbHideOutline,
                onCheckedChange = { checked -> updateConfig { copy(orbHideOutline = checked) } },
            )

            SettingsToggleItem(
                icon = com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon,
                title = "闲置自动半透明",
                subtitle = "无操作隐藏移动把手时同步淡化单钮语音球至 20%，减少画面遮挡，触碰立即恢复",
                checked = config.orbIdleDim,
                onCheckedChange = { checked -> updateConfig { copy(orbIdleDim = checked) } },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        // 当前形态独立外观与皮肤（语音条 4 槽位 / 单钮球）
        val activeSlotSkin = readSlotSkin(config, activeSkinSlot)
        val canResetCurrentTab = if (detailTab == 0) config.hasCustomBarSkin else config.hasCustomOrbSkin
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("语音悬浮窗自定义皮肤")
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (detailTab == 0) "悬浮语音条独立皮肤" else "单钮语音球独立皮肤",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (canResetCurrentTab) {
                    TextButton(
                        onClick = {
                            if (detailTab == 0) {
                                val oldFiles = listOfNotNull(
                                    config.barCardSkin.imageFile,
                                    config.barDeleteSkin.imageFile,
                                    config.barMicSkin.imageFile,
                                    config.barSendSkin.imageFile,
                                )
                                updateConfig { clearBarSkin() }
                                oldFiles.distinct().forEach { file ->
                                    if (file.isNotBlank() && file !in config.referencedSkinFiles()) {
                                        com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, file)
                                    }
                                }
                            } else {
                                val oldFile = config.orbSkinImageFile
                                updateConfig { clearOrbSkin() }
                                if (!oldFile.isNullOrBlank() && oldFile !in config.referencedSkinFiles()) {
                                    com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, oldFile)
                                }
                            }
                        },
                    ) { Text(if (detailTab == 0) "恢复语音条默认" else "恢复语音球默认") }
                }
            }
            Text(
                text = if (detailTab == 0) {
                    "支持为语音条背景及语音/删除/发送三颗按钮分别定制贴图、动图与配色；留空项自动继承主键盘皮肤。"
                } else {
                    "支持为单钮语音球定制贴图、动图、底色与图标角标色；留空项自动继承主键盘皮肤。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (detailTab == 0) {
                val barSlots = listOf(
                    VoicePadSkinSlot.BAR_CARD,
                    VoicePadSkinSlot.BAR_MIC,
                    VoicePadSkinSlot.BAR_DELETE,
                    VoicePadSkinSlot.BAR_SEND,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    barSlots.forEach { slot ->
                        val selected = selectedBarSlot == slot
                        val customized = !readSlotSkin(config, slot).isEmpty
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedBarSlot = slot },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (selected) 1.2.dp else 0.8.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (customized) "${slot.label}*" else slot.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 贴图 / 动图导入与操作
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        pendingPickSlot = activeSkinSlot
                        skinPicker.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (activeSlotSkin.imageFile != null) "更换${activeSkinSlot.label}贴图" else "导入贴图 / 动图", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (activeSlotSkin.imageFile != null) {
                    val fileName = activeSlotSkin.imageFile
                    if (com.kingzcheung.xime.settings.StudioSkinImageManager.isAnimatedFileName(context, fileName)) {
                        OutlinedButton(onClick = { launchReAdjustSkin(activeSkinSlot, fileName) }) {
                            Text("调位置")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            updateConfig {
                                writeSlotSkin(this, activeSkinSlot, activeSlotSkin.copy(imageFile = null, imageCrop = null))
                            }
                            if (fileName !in config.referencedSkinFiles()) {
                                com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, fileName)
                            }
                        },
                    ) { Text("清除图") }
                }
            }
            if (activeSlotSkin.imageFile != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${activeSkinSlot.label}贴图不透明度", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (kotlin.math.abs(activeSlotSkin.imageAlpha - 1f) > 0.01f) {
                            ResetDefaultCapsuleButton {
                                updateConfig {
                                    writeSlotSkin(this, activeSkinSlot, activeSlotSkin.copy(imageAlpha = 1f))
                                }
                            }
                        }
                        Text("${(activeSlotSkin.imageAlpha * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Slider(
                    value = activeSlotSkin.imageAlpha,
                    onValueChange = { v ->
                        val alpha = (v * 20f).roundToInt() / 20f
                        updateConfig {
                            writeSlotSkin(this, activeSkinSlot, activeSlotSkin.copy(imageAlpha = alpha))
                        }
                    },
                    valueRange = 0.1f..1f,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val bgSwatch = activeSlotSkin.bgArgb?.let(::Color) ?: MaterialTheme.colorScheme.surfaceContainerHigh
                val fgSwatch = activeSlotSkin.fgArgb?.let(::Color) ?: MaterialTheme.colorScheme.onSurface
                OutlinedButton(
                    onClick = {
                        val target = activeSkinSlot to true
                        pickingColorTarget = if (pickingColorTarget == target) null else target
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(bgSwatch)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (activeSlotSkin.bgArgb != null) "${activeSkinSlot.bgLabel}*" else activeSkinSlot.bgLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = {
                        val target = activeSkinSlot to false
                        pickingColorTarget = if (pickingColorTarget == target) null else target
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(fgSwatch)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (activeSlotSkin.fgArgb != null) "${activeSkinSlot.fgLabel}*" else activeSkinSlot.fgLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 原位展开调色面板（不另建 Dialog 窗口，全键盘弹出时零闪动、不抢焦点）
            val inlineColorTarget = pickingColorTarget?.takeIf { it.first == activeSkinSlot }
            if (inlineColorTarget != null) {
                val (slot, isBg) = inlineColorTarget
                val cur = readSlotSkin(config, slot)
                val fallbackColor = if (isBg) MaterialTheme.colorScheme.surfaceContainerHigh.toArgb() else MaterialTheme.colorScheme.onSurface.toArgb()
                val label = if (isBg) slot.bgLabel else slot.fgLabel
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${slot.label} $label",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { pickingColorTarget = null }) { Text("收起") }
                        }
                        StudioHsvaColorPicker(
                            title = label,
                            currentArgb = if (isBg) cur.bgArgb else cur.fgArgb,
                            fallbackArgb = fallbackColor,
                            includeAlpha = true,
                            onColorChange = { argb ->
                                updateConfig {
                                    val next = readSlotSkin(this, slot)
                                    writeSlotSkin(this, slot, if (isBg) next.copy(bgArgb = argb) else next.copy(fgArgb = argb))
                                }
                            },
                            onReset = {
                                updateConfig {
                                    val next = readSlotSkin(this, slot)
                                    writeSlotSkin(this, slot, if (isBg) next.copy(bgArgb = null) else next.copy(fgArgb = null))
                                }
                            },
                        )
                    }
                }
            }

            if (detailTab == 0) {
                // 语音条卡片与按键圆角独立微调
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("语音条外框圆角", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = config.barCornerRadiusDp?.let { "${it.roundToInt()} dp" } ?: "默认（15 dp）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (config.barCornerRadiusDp != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "重置",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { updateConfig { copy(barCornerRadiusDp = null) } }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Slider(
                    value = config.barCornerRadiusDp ?: 15f,
                    onValueChange = { v -> updateConfig { copy(barCornerRadiusDp = v.roundToInt().toFloat()) } },
                    valueRange = 0f..28f,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("语音条按键圆角", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = config.barKeyCornerRadiusDp?.let { "${it.roundToInt()} dp" } ?: "跟随全局",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (config.barKeyCornerRadiusDp != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "跟随全局",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { updateConfig { copy(barKeyCornerRadiusDp = null) } }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Slider(
                    value = config.barKeyCornerRadiusDp ?: 10f,
                    onValueChange = { v -> updateConfig { copy(barKeyCornerRadiusDp = v.roundToInt().toFloat()) } },
                    valueRange = 0f..24f,
                )
            }
        }

        if (detailTab == 0) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .settingsSearchAnchor("换行发送键自定义")
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Swipe,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "换行 / 发送键自定义",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { updateConfig { resetBarEnterDefaults() } },
                        modifier = Modifier.testTag("voice-bar-enter-reset"),
                    ) {
                        Text("恢复默认")
                    }
                }
                Text(
                    text = "自定义语音条右侧按键的点按、上滑和下滑触发动作，支持发送、换行、空格、清空、撤回、连续语音锁定或自定义文本。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger.entries.forEach { trigger ->
                    val action = config.barEnterAction(trigger)
                    val customText = config.barEnterCustomText(trigger)
                    val options = if (trigger == com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger.TAP) {
                        com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.TAP_OPTIONS
                    } else {
                        com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.SWIPE_OPTIONS
                    }
                    val active = action != com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.NONE
                    val pillBg = if (active) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val pillFg = if (active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val expandedTrigger = pickingBarEnterTrigger == trigger
                    val summaryLabel = if (action == com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.CUSTOM_TEXT) {
                        "自定义：${com.kingzcheung.xime.settings.FloatingVoicePadConfig.formatCustomTextPreview(customText, maxChars = 12, emptyFallback = "未设置")}"
                    } else {
                        action.label
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pickingBarEnterTrigger = if (expandedTrigger) null else trigger }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("voice-bar-enter:${trigger.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = trigger.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(48.dp),
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBg)
                                .border(
                                    width = if (expandedTrigger) 1.2.dp else 0.8.dp,
                                    color = if (expandedTrigger) MaterialTheme.colorScheme.primary else pillFg.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable { pickingBarEnterTrigger = if (expandedTrigger) null else trigger }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = summaryLabel,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = pillFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "点击更换动作",
                                tint = pillFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (expandedTrigger) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            FlowRow(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                options.forEach { opt ->
                                    SettingsChoiceChip(
                                        selected = opt == action,
                                        onClick = {
                                            pickingBarEnterTrigger = null
                                            updateConfig { withBarEnterAction(trigger, opt) }
                                        },
                                        label = opt.label,
                                        modifier = Modifier.testTag("voice-bar-enter-action:${trigger.id}:${opt.id}"),
                                    )
                                }
                            }
                        }
                    }
                    if (action == com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction.CUSTOM_TEXT) {
                        OutlinedTextField(
                            value = customText,
                            onValueChange = { text -> updateConfig { withBarEnterCustomText(trigger, text.take(64)) } },
                            singleLine = true,
                            label = { Text("${trigger.label}自定义输入内容") },
                            placeholder = { Text("例如：好的 / 马上来") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 54.dp, end = 6.dp, bottom = 4.dp)
                                .testTag("voice-bar-enter-custom:${trigger.id}"),
                        )
                    }
                }
            }
        }

        if (detailTab == 1) {
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("单钮球四向滑动")
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Swipe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "单钮球四向滑动自定义",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { updateConfig { resetDefaultSwipes() } },
                    modifier = Modifier.testTag("voice-pad-reset-swipes"),
                ) {
                    Text("恢复默认")
                }
            }
            Text(
                text = "点击右侧动作胶囊即可自由更换任意方向触发的功能，开关控制该方向是否启用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            com.kingzcheung.xime.settings.FloatingVoiceOrbDirection.entries.forEach { dir ->
                val enabled = config.isEnabled(dir)
                val rawAction = config.rawAction(dir)
                val effective = config.effectiveAction(dir)
                val pillBg = if (enabled && rawAction != com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
                val pillFg = if (enabled && rawAction != com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                val expandedDir = pickingDirection == dir
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { pickingDirection = if (expandedDir) null else dir }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("voice-orb-dir:${dir.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = dir.label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(48.dp),
                    )
                    // 醒目的可点击动作选择胶囊（带下拉箭头），原位展开选择不另建弹窗，避免全键盘闪动
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .border(
                                width = if (expandedDir) 1.2.dp else 0.8.dp,
                                color = if (expandedDir) MaterialTheme.colorScheme.primary else pillFg.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(999.dp),
                            )
                            .clickable { pickingDirection = if (expandedDir) null else dir }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val orbActionText = when {
                            !enabled -> "已关闭（${rawAction.shortLabel.ifEmpty { "无" }}）"
                            effective == com.kingzcheung.xime.settings.FloatingVoiceOrbAction.CUSTOM_TEXT ->
                                "自定义：${com.kingzcheung.xime.settings.FloatingVoicePadConfig.formatCustomTextPreview(config.customText(dir), maxChars = 12, emptyFallback = "未设置")}"
                            else -> effective.label
                        }
                        Text(
                            text = orbActionText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = pillFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "点击更换动作",
                            tint = pillFg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = enabled && rawAction != com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE,
                        onCheckedChange = { on ->
                            if (on && rawAction == com.kingzcheung.xime.settings.FloatingVoiceOrbAction.NONE) {
                                pickingDirection = dir
                            } else {
                                updateConfig { withDirectionEnabled(dir, on) }
                            }
                        },
                        modifier = Modifier.testTag("voice-orb-dir-switch:${dir.id}"),
                    )
                }
                if (expandedDir) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            com.kingzcheung.xime.settings.FloatingVoiceOrbAction.entries.forEach { action ->
                                val selected = action == effective
                                SettingsChoiceChip(
                                    selected = selected,
                                    onClick = {
                                        pickingDirection = null
                                        updateConfig { withDirectionAction(dir, action) }
                                    },
                                    label = action.label,
                                    modifier = Modifier.testTag("voice-orb-action:${dir.id}:${action.id}"),
                                )
                            }
                        }
                    }
                }
                if (enabled && effective == com.kingzcheung.xime.settings.FloatingVoiceOrbAction.CUSTOM_TEXT) {
                    OutlinedTextField(
                        value = config.customText(dir),
                        onValueChange = { text -> updateConfig { withDirectionCustomText(dir, text.take(64)) } },
                        singleLine = true,
                        label = { Text("${dir.label}自定义输入内容") },
                        placeholder = { Text("例如：收到 / 集合") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 54.dp, end = 6.dp, bottom = 4.dp)
                            .testTag("voice-orb-custom:${dir.id}"),
                    )
                }
            }
        }
        }
    }

    // 皮肤裁剪编辑器（语音条 4 槽位 + 单钮球共用）
    val activeSkinBmp = editingSkinBmp
    val activeEditingSlot = editingSkinSlot
    if (activeSkinBmp != null && activeEditingSlot != null) {
        val isAnim = editingSkinAnimatedUri != null || editingSkinAnimatedFile != null
        val animFile = remember(editingSkinAnimatedFile) {
            editingSkinAnimatedFile?.let { com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, it) }
        }
        val aspectRatio = remember(config.barWidthDp, config.barHeightDp, activeEditingSlot) {
            slotAspectRatio(config, activeEditingSlot)
        }
        val (outW, outH) = remember(activeEditingSlot, aspectRatio) {
            resolveCropOutputSize(activeEditingSlot.cropTarget, aspectRatio)
        }
        StudioSkinEditorDialog(
            target = activeEditingSlot.cropTarget,
            sourceBitmap = activeSkinBmp,
            isDarkPreview = false,
            saving = savingSkin,
            isAnimated = isAnim,
            isReAdjust = editingSkinAnimatedFile != null,
            initialCrop = editingSkinInitialCrop,
            animatedPreviewUri = editingSkinAnimatedUri,
            animatedPreviewFile = animFile,
            aspectRatioOverride = aspectRatio,
            onDismiss = { closeSkinEditor() },
            onConfirm = { scale, panX, panY, _ ->
                val crop = com.kingzcheung.xime.settings.StudioImageCropTransform(scale, panX, panY).normalized()
                val reAdjust = editingSkinAnimatedFile
                val animUri = editingSkinAnimatedUri
                if (reAdjust != null) {
                    val cur = readSlotSkin(config, activeEditingSlot)
                    updateConfig { writeSlotSkin(this, activeEditingSlot, cur.copy(imageCrop = crop)) }
                    android.widget.Toast.makeText(context, "已更新${activeEditingSlot.label}动图位置", android.widget.Toast.LENGTH_SHORT).show()
                    closeSkinEditor()
                    return@StudioSkinEditorDialog
                }
                savingSkin = true
                scope.launch {
                    val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val isCardBg = activeEditingSlot == VoicePadSkinSlot.BAR_CARD
                        if (animUri != null) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.importAnimatedImage(
                                context = context,
                                uri = animUri,
                                prefix = activeEditingSlot.cropTarget.prefix,
                                maxBytes = if (isCardBg) {
                                    com.kingzcheung.xime.settings.StudioSkinImageManager.MAX_OVERLAY_ANIMATED_BYTES
                                } else {
                                    com.kingzcheung.xime.settings.StudioSkinImageManager.MAX_KEY_ANIMATED_BYTES
                                },
                                bucket = if (isCardBg) {
                                    com.kingzcheung.xime.settings.StudioSkinImageBucket.BACKGROUND
                                } else {
                                    com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY
                                },
                            )
                        } else {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.renderAndSaveCropped(
                                context = context,
                                source = activeSkinBmp,
                                targetWidth = outW,
                                targetHeight = outH,
                                scale = scale,
                                panXFraction = panX,
                                panYFraction = panY,
                                prefix = activeEditingSlot.cropTarget.prefix,
                                preserveTransparency = true,
                            )
                        }
                    }
                    savingSkin = false
                    saved.onSuccess { fileName ->
                        val cur = readSlotSkin(config, activeEditingSlot)
                        val old = cur.imageFile
                        updateConfig {
                            writeSlotSkin(
                                this,
                                activeEditingSlot,
                                cur.copy(
                                    imageFile = fileName,
                                    imageCrop = if (animUri != null) crop else null,
                                ),
                            )
                        }
                        if (!old.isNullOrBlank() && old != fileName && old !in config.referencedSkinFiles()) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, old)
                        }
                        android.widget.Toast.makeText(
                            context,
                            if (animUri != null) "已应用${activeEditingSlot.label}动图皮肤" else "已应用${activeEditingSlot.label}贴图皮肤",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                        closeSkinEditor()
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "保存皮肤失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}
