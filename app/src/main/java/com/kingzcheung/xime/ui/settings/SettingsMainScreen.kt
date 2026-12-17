package com.kingzcheung.xime.ui.settings

import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.twotone.AppSettingsAlt
import androidx.compose.material.icons.twotone.Backup
import androidx.compose.material.icons.twotone.CloudDownload
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Draw
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Info
import androidx.compose.material.icons.twotone.KeyboardAlt
import androidx.compose.material.icons.twotone.Language
import androidx.compose.material.icons.twotone.MoreHoriz
import androidx.compose.material.icons.twotone.Storage
import androidx.compose.material.icons.twotone.Storefront
import androidx.compose.material.icons.twotone.ToggleOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
@Composable
fun SettingsMainContent(
    onNavigateToSchema: () -> Unit,
    onNavigateToMarket: () -> Unit = {},
    onNavigateToTheme: () -> Unit,
    onNavigateToKeyEffect: () -> Unit,
    onNavigateToLayoutDisplay: () -> Unit,
    onNavigateToDictionary: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    onNavigateToModelLocal: () -> Unit = {},
    onNavigateToHandwritingTraining: () -> Unit = {},
    onNavigateToSmartPrediction: () -> Unit,
    onNavigateToSpeechToText: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToClipboard: () -> Unit = {},
    onNavigateToBackup: () -> Unit = {},
    onNavigateToHardwareKeyboard: () -> Unit = {},
    onNavigateToLanguages: () -> Unit = {},
    onNavigateToRoute: (String) -> Unit = {},
    onThemeChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var entryStatus by remember { mutableStateOf(readMainEntryStatus(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // 实时监听偏好与自定义皮肤变更，让首页键盘总览始终反映最新配置。
    var prefRev by remember { mutableIntStateOf(0) }
    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> prefRev++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var resumeVisitTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            prefRev++
            resumeVisitTick++
            while (true) {
                entryStatus = readMainEntryStatus(context)
                kotlinx.coroutines.delay(500)
            }
        }
    }

    val waitingModelBytes by com.kingzcheung.xime.model.DefaultModelInstaller.waitingForWifiBytes.collectAsState()
    val updateState by com.kingzcheung.xime.update.AppUpdater.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showTopBarSponsorDialog by remember { mutableStateOf(false) }
    var debugForceToolbarAlert by remember { mutableStateOf(SponsorSupportPreferences.isDebugForceToolbarAlert(context)) }
    var popupConsumedVisitTick by remember { mutableIntStateOf(-1) }
    var updatePopupRelease by remember { mutableStateOf<Pair<com.kingzcheung.xime.update.AppRelease, Boolean>?>(null) }
    var autoMonthlyReportPopup by remember { mutableStateOf<com.kingzcheung.xime.stats.TypingMonthlyReport?>(null) }
    var milestoneSponsorPopup by remember { mutableStateOf<com.kingzcheung.xime.stats.MilestoneSponsorSnapshot?>(null) }

    fun hasActiveHomePopup(): Boolean =
        updatePopupRelease != null || autoMonthlyReportPopup != null ||
            milestoneSponsorPopup != null || showTopBarSponsorDialog

    // 检测到新版本后：立刻消掉键盘侧红标；仅在本次回前台尚未弹出其它主动弹窗时弹出更新内容窗。
    LaunchedEffect(updateState, resumeVisitTick) {
        if (resumeVisitTick <= 0) return@LaunchedEffect
        val pending = pendingUpdate(updateState) ?: return@LaunchedEffect
        com.kingzcheung.xime.update.AppUpdater.markUpdateBadgeSeen(context, pending.version)
        if (popupConsumedVisitTick != resumeVisitTick &&
            !hasActiveHomePopup() &&
            com.kingzcheung.xime.update.AppUpdater.shouldShowUpdatePopup(context, pending.version)
        ) {
            popupConsumedVisitTick = resumeVisitTick
            com.kingzcheung.xime.update.AppUpdater.markUpdatePopupShown(context, pending.version)
            updatePopupRelease = pending to false
        }
    }

    // 每次回到前台（含冷启动与 SINGLE_TOP 跨月复访）统一做一次更新检查 + 单弹窗仲裁，
    // 严格先在主线程确认未消费再落盘已读/已弹标记，杜绝更新窗与月报/里程碑窗并发叠弹。
    LaunchedEffect(resumeVisitTick) {
        if (resumeVisitTick <= 0) return@LaunchedEffect
        val visitTick = resumeVisitTick
        com.kingzcheung.xime.update.AppUpdater.checkIfDue(context)
        val pendingNow = pendingUpdate(com.kingzcheung.xime.update.AppUpdater.state.value)
        if (pendingNow != null) {
            com.kingzcheung.xime.update.AppUpdater.markUpdateBadgeSeen(context, pendingNow.version)
        }
        val updateWillPopup = pendingNow != null &&
            com.kingzcheung.xime.update.AppUpdater.shouldShowUpdatePopup(context, pendingNow.version)
        if (updateWillPopup && pendingNow != null) {
            if (popupConsumedVisitTick != visitTick && !hasActiveHomePopup()) {
                popupConsumedVisitTick = visitTick
                com.kingzcheung.xime.update.AppUpdater.markUpdatePopupShown(context, pendingNow.version)
                updatePopupRelease = pendingNow to false
            }
        } else if (popupConsumedVisitTick != visitTick && !hasActiveHomePopup()) {
            val popupDecision = withContext(Dispatchers.IO) {
                val statsEnabled = com.kingzcheung.xime.stats.TypingStats.isEnabled(context)
                if (!statsEnabled) {
                    null to null
                } else {
                    val snap = com.kingzcheung.xime.stats.TypingStats.snapshot(context)
                    val today = com.kingzcheung.xime.stats.TypingStats.today()
                    val monthly = com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.autoPopupCandidate(
                        stats = snap,
                        todayEpochDay = today,
                        lastAutoShownYearMonthCode = SponsorSupportPreferences.lastAutoShownMonthlyReportYm(context),
                    )
                    if (monthly != null) {
                        monthly to null
                    } else if (SponsorSupportPreferences.ENABLED) {
                        val milestone = com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.milestoneCandidate(
                            stats = snap,
                            isSupporter = SponsorSupportPreferences.isSupporter(context),
                            alreadyShown = SponsorSupportPreferences.isMilestonePopupShown(context),
                        )
                        null to milestone
                    } else {
                        null to null
                    }
                }
            }
            // 返回主线程后再二次校验：若等待 IO 期间异步更新检查已先弹了更新窗，则本次不叠弹、也不提前落盘已读。
            if (popupConsumedVisitTick == visitTick || hasActiveHomePopup()) return@LaunchedEffect
            val monthly = popupDecision.first
            val milestone = popupDecision.second
            if (monthly != null) {
                popupConsumedVisitTick = visitTick
                SponsorSupportPreferences.markMonthlyReportAutoShown(context, monthly.yearMonthCode)
                autoMonthlyReportPopup = monthly
            } else if (milestone != null) {
                popupConsumedVisitTick = visitTick
                SponsorSupportPreferences.markMilestonePopupShown(context)
                milestoneSponsorPopup = milestone
            }
        }
    }

    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeBottomDp = with(density) { imeBottomPx.toDp() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    if (SponsorSupportPreferences.ENABLED) {
                        TextButton(
                            onClick = { showTopBarSponsorDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = null,
                                tint = SponsorHeartRed,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "赞助",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                    TypingStatsTitleEntry { onNavigateToRoute(SettingsRoutes.TypingStats) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    navigationIconContentColor = Color.Unspecified,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .settingsGutterScroll(listState, scrollBehavior.nestedScrollConnection)
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .consumeWindowInsets(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 4.dp,
                bottom = maxOf(innerPadding.calculateBottomPadding(), imeBottomDp) + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "search_bar") {
                SettingsSearchField(searchQuery, { searchQuery = it })
            }
            item(key = "deploy_banner") {
                DeploymentStatusBanner()
            }

            if (searchQuery.isNotBlank()) {
                item(key = "search_results") {
                    SettingsSearchResults(searchQuery) { entry ->
                        if (entry.target == SEARCH_TARGET_CUSTOM_LAYOUT) {
                            context.startActivity(Intent(context, com.kingzcheung.xime.CustomLayoutActivity::class.java))
                        } else {
                            onNavigateToRoute(entry.target)
                        }
                    }
                }
            } else {
                // 状态提示条（仅在需要时出现）
                if (waitingModelBytes > 0) {
                    item(key = "wifi_model") {
                        SettingsSection(title = stringResource(R.string.section_model_download), searchKey = "模型下载") {
                            SettingsItem(
                                icon = Icons.TwoTone.CloudDownload,
                                title = stringResource(R.string.item_wait_wifi_title),
                                searchKey = "等连上 Wi-Fi 再下载模型",
                                subtitle = stringResource(R.string.item_wait_wifi_summary, formatModelMegabytes(waitingModelBytes)),
                                status = stringResource(R.string.status_wait_wifi),
                                statusTone = SettingsStatusTone.WARNING,
                                onClick = { com.kingzcheung.xime.model.DefaultModelInstaller.allowMeteredDownload(context) },
                            )
                        }
                    }
                }
                pendingUpdate(updateState)?.let { release ->
                    item(key = "app_update") { AppUpdateHomeNotice(release, onNavigateToAbout) }
                }
                if (!entryStatus.imeEnabled || !entryStatus.imeSelected) {
                    item(key = "ime_setup") {
                        SettingsSection {
                            SettingsItem(
                                icon = Icons.TwoTone.AppSettingsAlt,
                                title = stringResource(R.string.item_enable_ime_title),
                                searchKey = "启用输入法",
                                subtitle = stringResource(R.string.item_enable_ime_summary),
                                status = if (entryStatus.imeEnabled) stringResource(R.string.status_set) else stringResource(R.string.status_not_set),
                                statusTone = if (entryStatus.imeEnabled) SettingsStatusTone.OK else SettingsStatusTone.WARNING,
                                onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                            SettingsItem(
                                icon = Icons.TwoTone.ToggleOn,
                                title = stringResource(R.string.item_select_ime_title),
                                searchKey = "选择输入法",
                                subtitle = stringResource(R.string.item_select_ime_summary),
                                status = if (entryStatus.imeSelected) stringResource(R.string.status_set) else stringResource(R.string.status_not_set),
                                statusTone = if (entryStatus.imeSelected) SettingsStatusTone.OK else SettingsStatusTone.WARNING,
                                onClick = {
                                    val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                    imm.showInputMethodPicker()
                                },
                            )
                        }
                    }
                }

                // 核心：交互式实时键盘预览画布（点击 4 个真实分区直接进入对应二级设置页）
                item(key = "spatial_canvas") {
                    SpatialHomeKeyboardCanvas(
                        context = context,
                        tick = prefRev,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        onOpenZone = { zone -> onNavigateToRoute(SettingsRoutes.zone(zone.key)) },
                    )
                }

                // 非空间功能模块：键盘下方双列紧凑卡片入口
                item(key = "non_spatial_header") {
                    Text(
                        text = "功能与系统",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                    )
                }

                item(key = "module_grid") {
                    val availableRelease = pendingUpdate(updateState)
                    val showAboutUpdateBadge = availableRelease != null || debugForceToolbarAlert
                    val isDarkTheme = MaterialTheme.colorScheme.background.red * 0.299f +
                        MaterialTheme.colorScheme.background.green * 0.587f +
                        MaterialTheme.colorScheme.background.blue * 0.114f < 0.5f
                    val hardwareConnectedBlue = if (isDarkTheme) Color(0xFF64B5F6) else Color(0xFF1976D2)
                    val modules = listOf(
                        HomeModuleItem(
                            icon = Icons.TwoTone.Language,
                            title = stringResource(R.string.item_languages_title),
                            subtitle = "双拼与中英规则",
                            onClick = onNavigateToLanguages,
                        ),
                        HomeModuleItem(
                            icon = Icons.AutoMirrored.TwoTone.MenuBook,
                            title = stringResource(R.string.item_dictionary_title),
                            subtitle = "短语与查词",
                            onClick = onNavigateToDictionary,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.GraphicEq,
                            title = "语音输入",
                            subtitle = if (entryStatus.sttEnabled) "已启用听写" else "离线与在线",
                            onClick = onNavigateToSpeechToText,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.ContentPaste,
                            title = stringResource(R.string.item_clipboard_title),
                            subtitle = "面板与同步",
                            onClick = onNavigateToClipboard,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Storage,
                            title = "存储空间",
                            subtitle = "空间占用与清理",
                            onClick = { onNavigateToRoute(SettingsRoutes.StorageSpace) },
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.KeyboardAlt,
                            title = stringResource(R.string.item_hardware_title),
                            subtitle = if (entryStatus.keyboardConnected) "实体键盘已连" else "外接与蓝牙",
                            subtitleHighlightColor = if (entryStatus.keyboardConnected) hardwareConnectedBlue else null,
                            onClick = onNavigateToHardwareKeyboard,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Storefront,
                            title = stringResource(R.string.item_extensions_title),
                            subtitle = "方案与插件",
                            onClick = onNavigateToMarket,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Backup,
                            title = "备份与配置包",
                            subtitle = "整机与分享",
                            onClick = onNavigateToBackup,
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.MoreHoriz,
                            title = "通用与系统",
                            subtitle = "语言与统计",
                            onClick = { onNavigateToRoute(SettingsRoutes.Other) },
                        ),
                        HomeModuleItem(
                            icon = Icons.TwoTone.Info,
                            title = stringResource(R.string.item_about_title),
                            subtitle = when {
                                availableRelease != null -> "发现 ${availableRelease.version}"
                                debugForceToolbarAlert -> "发现新版本"
                                else -> "版本与鸣谢"
                            },
                            subtitleAlert = showAboutUpdateBadge,
                            onClick = onNavigateToAbout,
                        ),
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        modules.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { mod ->
                                    HomeModuleCard(
                                        item = mod,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (com.kingzcheung.xime.BuildConfig.DEBUG) {
                    item(key = "onboarding_debug_preview_bar") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "调试预览（仅 Debug 可见）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    TextButton(
                                        onClick = { onNavigateToRoute(SettingsRoutes.SetupWizardPreview) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text("向导", style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(
                                        onClick = { onNavigateToRoute(SettingsRoutes.FeatureHighlights) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text("亮点", style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(
                                        onClick = {
                                            val next = !debugForceToolbarAlert
                                            debugForceToolbarAlert = next
                                            SponsorSupportPreferences.setDebugForceToolbarAlert(context, next)
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text(
                                            text = if (debugForceToolbarAlert) "提醒红标：开" else "提醒红标：关",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (debugForceToolbarAlert) SponsorHeartRed else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            val real = pendingUpdate(updateState)
                                            updatePopupRelease = if (real != null) {
                                                real to false
                                            } else {
                                                com.kingzcheung.xime.update.AppRelease(
                                                    version = "V2.0",
                                                    tag = "V2.0",
                                                    pageUrl = com.kingzcheung.xime.update.AppUpdateCatalog.RELEASES_PAGE,
                                                    asset = com.kingzcheung.xime.update.AppReleaseAsset(
                                                        name = "CJIME-V2.0-arm64-v8a.apk",
                                                        url = com.kingzcheung.xime.update.AppUpdateCatalog.RELEASES_PAGE,
                                                        sizeBytes = 46L * 1024 * 1024,
                                                        sha256 = null,
                                                    ),
                                                    releaseNotes = """
                                                        ### 本次更新内容（预览示例）
                                                        - 全新 CJ 桌面图标与工具栏品牌菜单按钮
                                                        - 打字月报新增组合人设、指尖运动量与冤家键位盘点
                                                        - 横屏游戏悬浮键盘支持更大调节范围并修复保存失效问题
                                                        - 优化语音听写中途移光标时的残句处理
                                                    """.trimIndent(),
                                                ) to true
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text("更新弹窗", style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                autoMonthlyReportPopup = withContext(Dispatchers.IO) {
                                                    val snap = com.kingzcheung.xime.stats.TypingStats.snapshot(context)
                                                    val today = com.kingzcheung.xime.stats.TypingStats.today()
                                                    val months = com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.availableMonths(snap, today)
                                                    val preferred = months.firstOrNull { (y, m) ->
                                                        com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.build(snap, y, m, today).totalChars > 0L
                                                    } ?: months.first()
                                                    val built = com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.build(
                                                        snap,
                                                        preferred.first,
                                                        preferred.second,
                                                        today,
                                                    )
                                                    if (built.totalChars > 0L) {
                                                        built
                                                    } else {
                                                        buildDebugSampleMonthlyReport(today)
                                                    }
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text("月报弹窗", style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                milestoneSponsorPopup = withContext(Dispatchers.IO) {
                                                    val snap = com.kingzcheung.xime.stats.TypingStats.snapshot(context)
                                                    val real = com.kingzcheung.xime.stats.TypingMonthlyReportCalculator.buildMilestoneSnapshot(snap)
                                                    if (real.totalChars > 0L) {
                                                        real
                                                    } else {
                                                        com.kingzcheung.xime.stats.MilestoneSponsorSnapshot(
                                                            activeDays = 10,
                                                            totalChars = 18_640L,
                                                            totalCorrections = 236L,
                                                            totalActiveMs = 9_600_000L,
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Text("里程碑弹窗", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTopBarSponsorDialog) {
        SponsorSupportDialog(onDismiss = { showTopBarSponsorDialog = false })
    }
    updatePopupRelease?.let { (release, isPreview) ->
        AppUpdateAvailableDialog(
            release = release,
            updateState = updateState,
            onDismiss = { updatePopupRelease = null },
            previewOnly = isPreview,
        )
    }
    autoMonthlyReportPopup?.let { report ->
        TypingMonthlyReportPopupDialog(
            report = report,
            onDismiss = { autoMonthlyReportPopup = null },
            onOpenFullHistory = {
                autoMonthlyReportPopup = null
                onNavigateToRoute(SettingsRoutes.TypingMonthlyReport)
            },
        )
    }
    milestoneSponsorPopup?.let { milestone ->
        SponsorSupportDialog(
            onDismiss = { milestoneSponsorPopup = null },
            milestone = milestone,
        )
    }
}

private fun buildDebugSampleMonthlyReport(todayEpochDay: Int): com.kingzcheung.xime.stats.TypingMonthlyReport {
    val today = java.time.LocalDate.ofEpochDay(todayEpochDay.toLong())
    val ym = java.time.YearMonth.of(today.year, today.monthValue).minusMonths(1)
    val len = ym.lengthOfMonth()
    val daily = List(len) { idx -> if (idx % 5 == 4) 0L else 620L + ((idx * 173) % 1480) }
    return com.kingzcheung.xime.stats.TypingMonthlyReport(
        year = ym.year,
        month = ym.monthValue,
        isCurrentMonth = false,
        totalChars = daily.sum(),
        activeDays = daily.count { it > 0L },
        daysInPeriod = len,
        avgCharsPerActiveDay = daily.sum() / daily.count { it > 0L }.coerceAtLeast(1),
        longestStreakInMonth = 9,
        bestDayOfMonth = daily.indices.maxByOrNull { daily[it] }?.plus(1),
        bestDayChars = daily.maxOrNull() ?: 0L,
        avgSpeed = 68L,
        firstPickRate = 0.84,
        deleteRate = 0.08,
        keysPerChar = 1.92,
        activeMs = 15_420_000L,
        corrections = 342L,
        assocChars = 1_280L,
        pastedChars = 460L,
        totalKeys = 46_200L,
        dailyChars = daily,
        weekdayChars = listOf(4200L, 4800L, 5100L, 4600L, 5900L, 3100L, 2800L),
        busiestWeekdayIndex = 4,
        prevMonthChars = (daily.sum() * 0.86).toLong(),
        hourlyChars = List(24) { h ->
            when (h) {
                in 0..2 -> 420L
                in 9..11 -> 1_650L
                in 14..17 -> 1_900L
                in 20..23 -> 2_480L
                else -> 320L
            }
        },
        peakHour = 22,
        chronotypeLabel = "夜间畅聊派",
        sourceBreakdown = listOf(
            com.kingzcheung.xime.stats.TypingStatsData.Source.DOUBLE_PINYIN to 18_200L,
            com.kingzcheung.xime.stats.TypingStatsData.Source.VOICE to 3_400L,
            com.kingzcheung.xime.stats.TypingStatsData.Source.ENGLISH to 1_920L,
        ),
        fixBreakdown = listOf(
            com.kingzcheung.xime.stats.TypingStatsData.Fix.REPLACE to 196L,
            com.kingzcheung.xime.stats.TypingStatsData.Fix.SWAP to 68L,
            com.kingzcheung.xime.stats.TypingStatsData.Fix.MISSING to 49L,
            com.kingzcheung.xime.stats.TypingStatsData.Fix.EXTRA to 29L,
        ),
        topWrongPairs = listOf(
            Triple('n', 'm', 42L),
            Triple('i', 'o', 31L),
            Triple('e', 'r', 24L),
        ),
    )
}

private data class HomeModuleItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val badge: String? = null,
    val badgePositive: Boolean = false,
    val badgeAlert: Boolean = false,
    val subtitleAlert: Boolean = false,
    val subtitleHighlightColor: Color? = null,
    val onClick: () -> Unit,
)

@Composable
private fun HomeModuleCard(
    item: HomeModuleItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = item.onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = when {
                                item.badgeAlert -> SponsorHeartRed
                                item.badgePositive -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        ) {
                            Text(
                                text = item.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    item.badgeAlert -> Color.White
                                    item.badgePositive -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (item.subtitleAlert || item.subtitleHighlightColor != null) FontWeight.Medium else FontWeight.Normal,
                    color = when {
                        item.subtitleAlert -> SponsorHeartRed
                        item.subtitleHighlightColor != null -> item.subtitleHighlightColor
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 首页入口右侧的状态：输入法启用/选中、实体键盘连接、当前主题。 */
internal data class MainEntryStatus(
    val imeEnabled: Boolean = false,
    val imeSelected: Boolean = false,
    val keyboardConnected: Boolean = false,
    val themeName: String = "",
    val sttEnabled: Boolean = false,
)

internal fun readMainEntryStatus(context: android.content.Context): MainEntryStatus {
    val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    val input = context.getSystemService(android.content.Context.INPUT_SERVICE) as? android.hardware.input.InputManager
    val devices: List<android.view.InputDevice> =
        input?.let { manager -> manager.inputDeviceIds.map { id -> manager.getInputDevice(id) }.filterNotNull() }.orEmpty()
    val theme = com.kingzcheung.xime.ui.theme.KeyboardThemes.getThemeById(SettingsPreferences.getKeyboardTheme(context)).name
    val glass = com.kingzcheung.xime.settings.FrostedGlassPreferences.read(context).enabled
    return MainEntryStatus(
        imeEnabled = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true,
        imeSelected = isCyimeSelected(context),
        keyboardConnected = com.kingzcheung.xime.service.hasPhysicalTextKeyboard(
            devices,
            com.kingzcheung.xime.settings.HardwareKeyboardPreferences.typedKeyboards(context),
        ),
        themeName = if (glass) context.getString(R.string.status_glass_suffix, theme) else theme,
        sttEnabled = SettingsPreferences.isSttEnabled(context),
    )
}

/** 下载提示里的大小：和模型管理里写的 MB 一样按 1024 × 1024 字节算，取整。 */
internal fun formatModelMegabytes(bytes: Long): String = "${(bytes + 524_288) / 1_048_576} MB"

/** 首页上直接开关或重置统计时让标题栏的小字立即重读。 */
private val typingStatsSwitched = mutableIntStateOf(0)

internal fun notifyTypingStatsChanged() {
    typingStatsSwitched.intValue++
}

/** 标题栏右边一行小字：今天打了多少字，点进打字统计。关掉统计后不显示。 */
@Composable
private fun TypingStatsTitleEntry(onClick: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var summary by remember { mutableStateOf<com.kingzcheung.xime.stats.TypingStatsData?>(null) }
    LaunchedEffect(lifecycle, typingStatsSwitched.intValue) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            summary = if (!com.kingzcheung.xime.stats.TypingStats.isEnabled(context)) {
                null
            } else {
                withContext(Dispatchers.IO) { com.kingzcheung.xime.stats.TypingStats.snapshot(context) }
            }
        }
    }
    val stats = summary ?: return
    val today = com.kingzcheung.xime.stats.TypingStats.today()
    TextButton(onClick = onClick) {
        Text(
            "今天 ${com.kingzcheung.xime.stats.TypingStatsText.count(stats.chars(today))} 字",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}
