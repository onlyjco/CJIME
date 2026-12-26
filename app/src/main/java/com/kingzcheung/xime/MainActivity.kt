package com.kingzcheung.xime

import android.content.Intent
import android.Manifest
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.ImportManager
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.settings.SettingsScreen
import com.kingzcheung.xime.ui.settings.SettingsNavigationRequest
import com.kingzcheung.xime.ui.settings.SetupWizardScreen
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class PendingSharedImport(
    val uri: android.net.Uri,
    val mime: String?,
    val displayName: String,
    val kind: String,
    val isImage: Boolean,
    val isPlugin: Boolean,
)

class MainActivity : ComponentActivity() {
    private var settingsNavigationRequest by mutableStateOf<SettingsNavigationRequest?>(null)
    private var pendingSharedImports by mutableStateOf<List<PendingSharedImport>>(emptyList())
    private var importedThemeFileName by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSharedIntent(intent)
        if (com.kingzcheung.xime.platform.ImeEnableRecovery.handleRestoreShortcut(this, intent) ==
            com.kingzcheung.xime.platform.ImeEnableRecovery.RestoreResult.OPENED_SETTINGS
        ) {
            return
        }
        // 键盘菜单「设置」带的是首页（main），回到设置首页；长按跳转带具体页面。没带页面的不动导航。
        // 插件授权页：冷启动走 initialPluginId，已打开时直接进该插件的详情页；面板里的「设置」直接进设置页。
        (intent.getStringExtra("open_plugin_id")?.let { pluginLaunchRoute(it, intent.getBooleanExtra(EXTRA_OPEN_PLUGIN_SETTINGS, false)) }
            ?: intent.getStringExtra("open_fragment"))?.let { route ->
            settingsNavigationRequest = SettingsNavigationRequest(
                route, (settingsNavigationRequest?.id ?: 0) + 1,
            )
        }
    }
    
    companion object {
        private const val TAG = "MainActivity"
        private const val MAX_SHARED_IMAGE_BYTES = 16L * 1024L * 1024L
        private const val MAX_SHARED_IMAGE_DIMENSION = 8192
        /** A real permission dialog takes the user longer than this to answer. */
        private const val NO_DIALOG_MS = 500L

        /** 插件面板「设置」：直接进插件设置页，不经过详情页（11-03 要点两次设置）。 */
        const val EXTRA_OPEN_PLUGIN_SETTINGS = "open_plugin_settings"

        /** 打开插件时落到哪一页：一个插件一页，联网授权也在设置页；只有已下架的进详情页。[settings] 留着兼容旧调用。 */
        @Suppress("UNUSED_PARAMETER")
        fun pluginLaunchRoute(pluginId: String, settings: Boolean): String =
            com.kingzcheung.xime.ui.settings.pluginPageRoute(pluginId)

        /** 构造跳转到指定插件那一页的 Intent（联网被拦时，IME 等后台场景调用）。 */
        fun buildPluginAuthIntent(context: android.content.Context, pluginId: String): Intent {
            return Intent(context, MainActivity::class.java).apply {
                putExtra("open_fragment", "plugins")
                putExtra("open_plugin_id", pluginId)
                // 设置已打开时只带 NEW_TASK 不会调 onNewIntent，停在旧页面；和 settingsActivityIntent 一样复用。
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }

        /** 构造直接打开指定插件设置页的 Intent（键盘里插件面板的「设置」）。 */
        fun buildPluginSettingsIntent(context: android.content.Context, pluginId: String): Intent {
            return Intent(context, MainActivity::class.java).apply {
                putExtra("open_fragment", "plugins")
                putExtra("open_plugin_id", pluginId)
                putExtra(EXTRA_OPEN_PLUGIN_SETTINGS, true)
                // 设置已打开时只带 NEW_TASK 不会调 onNewIntent，停在旧页面；和 settingsActivityIntent 一样复用。
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
    }

    /**
     * 设置首页再按返回：结束设置，并把最近任务里那张 CyIME 卡片一起删掉（finishAndRemoveTask）。
     * 和讯飞一样，退出后卡片就没了，要用时从键盘工具栏的「设置」再进（11-25 ColorOS 12 用户的请求）。
     *
     * 为什么连卡片都要管？吐槽 OPPO 的 ColorOS（一加、realme 同一套）：
     * - Android 12 起，返回键在桌面图标打开的首页上不再结束界面，只把任务挪到后台。这是 AOSP 的规矩，本身没毛病，
     *   结果就是退出设置后最近任务里还挂着一张 CyIME 卡片。
     * - 别家系统划掉这张卡片，输入法照常能用。ColorOS 偏不：划掉卡片＝把整个 CyIME 连同正在用的输入法服务一起干掉，
     *   而且不让它自己回来（ColorOS 12 / Android 12 用户：「划掉进程就被删掉了，需要重新唤醒输入法」）。
     *   用户只是想关个设置页，ColorOS 顺手把他的键盘也拆了。它没有任何公开接口能说「这是正在用的输入法，别动」，
     *   我们只能自己躲：退出时不留卡片，用户就没东西可划。
     * 所有手机都这样做：设置页的卡片本来就没用处。按 Home 键离开不受影响，最近任务里照常能切回来。
     *
     * 没用 excludeFromRecents：那样从浏览器复制 API Key 再切回来时，最近任务里找不到设置页。
     * 没把设置拆成单独进程：设置页和键盘共用偏好监听和 Rime 引擎，拆开要动的地方太多。
     *
     * 在 onCreate 最前面注册、不绑生命周期：导航、向导里的返回处理都在它之后加，优先级比它高，
     * 只有它们都不接（已经在设置首页）时才轮到这里。
     */
    private val exitSettingsTask = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = finishAndRemoveTask()
    }

    override fun onDestroy() {
        prewarmScope.cancel()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        com.kingzcheung.xime.platform.ImeEnableRecovery.onWindowFocusChanged(this, hasFocus)
    }
    
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        // Denied at once with no dialog: refused before with "don't ask again" (or twice on Android 11+). The
        // system will never ask again, so the only way left is the app's settings page; the user is sent there.
        val noDialog = !isGranted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) &&
            android.os.SystemClock.uptimeMillis() - permissionAskedAt < NO_DIALOG_MS
        if (noDialog) {
            PermissionHelper.onSentToAppSettings()
            com.kingzcheung.xime.ui.i18n.UiToast.makeText(this, "麦克风权限之前被拒绝过，请在设置的「权限」里允许麦克风", Toast.LENGTH_LONG).show()
            try {
                // Its own task: finishAndRemoveTask below must not take the settings page with it.
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { Log.w(TAG, "App settings page unavailable", e) }
        } else {
            PermissionHelper.onRecordAudioResult(isGranted)
            if (isGranted) {
                com.kingzcheung.xime.ui.i18n.UiToast.makeText(this, "麦克风权限已授权", Toast.LENGTH_SHORT).show()
            } else {
                com.kingzcheung.xime.ui.i18n.UiToast.makeText(this, "麦克风权限被拒绝，无法使用语音输入", Toast.LENGTH_SHORT).show()
            }
        }
        finishAndRemoveTask()
    }
    /** When the permission request started; a denial faster than this came without a dialog. */
    private var permissionAskedAt = 0L
    
    private val prewarmScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    private fun prewarmKeyboardConfig() {
        if (RimeEngine.isInitialized()) return
        prewarmScope.launch {
            try {
                KeysConfigHelper.loadConfig(this@MainActivity)
            } catch (e: Exception) {
                Log.w(TAG, "Keyboard config pre-warm failed, will load on demand", e)
            }
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(exitSettingsTask)
        enableEdgeToEdge()
        com.kingzcheung.xime.ui.settings.SettingsRefreshRate.apply(this)
        
        // The Application owns engine preparation, including installation and deployment.
        prewarmKeyboardConfig()
        com.kingzcheung.xime.platform.ImeEnableRecovery.recordAndCheck(applicationContext)
        com.kingzcheung.xime.platform.ImeEnableRecovery.publishRestoreShortcut(applicationContext)

        handleSharedIntent(intent)
        if (com.kingzcheung.xime.platform.ImeEnableRecovery.handleRestoreShortcut(this, intent) ==
            com.kingzcheung.xime.platform.ImeEnableRecovery.RestoreResult.OPENED_SETTINGS
        ) {
            finish()
            return
        }
        
        val requestPermission = intent?.getStringExtra("request_permission")
        if (requestPermission == PermissionHelper.PERMISSION_RECORD_AUDIO) {
            if (!PermissionHelper.hasRecordAudioPermission(this)) {
                permissionAskedAt = android.os.SystemClock.uptimeMillis()
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                PermissionHelper.onRecordAudioResult(true)
                com.kingzcheung.xime.ui.i18n.UiToast.makeText(this, "麦克风权限已授权", Toast.LENGTH_SHORT).show()
                finishAndRemoveTask()
            }
            return
        }
        
        val openFragment = intent?.getStringExtra("open_fragment")
        val openPluginId = intent?.getStringExtra("open_plugin_id")
        val openPluginSettings = intent?.getBooleanExtra(EXTRA_OPEN_PLUGIN_SETTINGS, false) == true

        com.kingzcheung.xime.model.DefaultModelInstaller.start(applicationContext)

        setContent { com.kingzcheung.xime.ui.i18n.ProvideUiTranslations {
            val context = this
            val setupCompleted = SettingsPreferences.isSetupCompleted(context)
            var showWizard by remember { mutableStateOf(!setupCompleted) }
            var wizardToSettings by remember { mutableStateOf(false) }
            var darkMode by remember { mutableIntStateOf(SettingsPreferences.getEffectiveDarkMode(context)) }
            var keyboardTheme by remember { mutableStateOf(SettingsPreferences.getKeyboardTheme(context)) }

            // Theme changes can also come from the IME while this activity stays
            // open. Its existing composition must follow the same saved choice.
            DisposableEffect(context) {
                val preferences = SettingsPreferences.getPrefsPublic(context)
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == null || key == "keyboard_theme" || key == "dark_mode") {
                        darkMode = SettingsPreferences.getEffectiveDarkMode(context)
                        keyboardTheme = SettingsPreferences.getKeyboardTheme(context)
                    }
                }
                preferences.registerOnSharedPreferenceChangeListener(listener)
                onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            
            // 设置页深浅色独立跟随手机系统，与键盘深浅色模式解耦。
            val isDarkTheme = isSystemInDarkTheme()

            XimeTheme(darkTheme = isDarkTheme, themeId = keyboardTheme) {
                val view = LocalView.current
                if (!view.isInEditMode) {
                    DisposableEffect(isDarkTheme) {
                        val window = (view.context as? ComponentActivity)?.window
                        if (window != null) {
                            val controller = WindowInsetsControllerCompat(window, view)
                            controller.isAppearanceLightStatusBars = !isDarkTheme
                            controller.isAppearanceLightNavigationBars = !isDarkTheme
                        }
                        onDispose { }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    com.kingzcheung.xime.ui.settings.SettingsWidthLimit {
                    if (showWizard) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            SetupWizardScreen(
                                visible = !wizardToSettings,
                                onNavigateToSchemaSettings = { wizardToSettings = true },
                                onCompleted = {
                                    showWizard = false
                                }
                            )
                            if (wizardToSettings) {
                                SettingsScreen(
                                    initialRoute = "schema",
                                    onThemeChanged = {
                                        darkMode = SettingsPreferences.getEffectiveDarkMode(context)
                                        keyboardTheme = SettingsPreferences.getKeyboardTheme(context)
                                    },
                                    onWizardBack = { wizardToSettings = false }
                                )
                            }
                        }
                    } else {
                        SettingsScreen(
                            initialRoute = openFragment,
                            initialPluginId = openPluginId,
                            initialPluginSettings = openPluginSettings,
                            navigationRequest = settingsNavigationRequest,
                            onThemeChanged = {
                                darkMode = SettingsPreferences.getEffectiveDarkMode(context)
                                keyboardTheme = SettingsPreferences.getKeyboardTheme(context)
                            }
                        )
                    }
                    }

                    // 装的不是作者签名的包就提示（每次打开设置一次）。
                    com.kingzcheung.xime.security.InstallIntegrityWarning()

                    val queuedImports = pendingSharedImports
                    if (queuedImports.isNotEmpty()) {
                        val hasPlugin = queuedImports.any { it.isPlugin }
                        AlertDialog(
                            onDismissRequest = { pendingSharedImports = emptyList() },
                            title = { Text("确认导入外部文件") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "来自其他应用的分享文件（共 ${queuedImports.size} 项），请确认来源可信后再导入：",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    queuedImports.take(6).forEach { item ->
                                        Text(
                                            "- [${item.kind}] ${item.displayName}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (queuedImports.size > 6) {
                                        Text(
                                            "等共 ${queuedImports.size} 个文件",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (hasPlugin) {
                                        Text(
                                            "提示：外部插件包 (.xipk) 不能覆盖官方插件，且首次导入默认保持未启用，需在「插件管理」中确认后才会运行。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    val toImport = pendingSharedImports
                                    pendingSharedImports = emptyList()
                                    toImport.forEach { item ->
                                        if (item.isImage) importThemeImage(item.uri, item.mime.orEmpty())
                                        else importSchema(item.uri)
                                    }
                                }) { Text("确认导入") }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingSharedImports = emptyList() }) { Text("取消") }
                            },
                        )
                    }

                    val importedBg = importedThemeFileName
                    if (importedBg != null) {
                        AlertDialog(
                            onDismissRequest = { importedThemeFileName = null },
                            title = { Text("背景图已导入") },
                            text = {
                                Text("已保存至 rime/themes/$importedBg。需要配置模板时可点击下方按钮复制（不会自动覆盖剪贴板）。")
                            },
                            confirmButton = {
                                Button(onClick = {
                                    copyThemeConfigTemplate(importedBg)
                                    importedThemeFileName = null
                                    com.kingzcheung.xime.ui.i18n.UiToast.makeText(
                                        this@MainActivity,
                                        "配置模板已复制到剪贴板",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }) { Text("复制配置模板") }
                            },
                            dismissButton = {
                                TextButton(onClick = { importedThemeFileName = null }) { Text("关闭") }
                            },
                        )
                    }
                }
            }
        }}
    }
    
    private fun handleSharedIntent(intent: Intent?) {
        if (intent == null) return
        val rawEntries: List<Pair<android.net.Uri, String?>> = when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM) ?: return
                listOf(uri to intent.type)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val uris = intent.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM) ?: return
                uris.map { it to intent.type }
            }
            else -> return
        }
        val accepted = mutableListOf<PendingSharedImport>()
        var rejectedFileUri = false
        for ((uri, mime) in rawEntries) {
            if (uri.scheme.equals("file", ignoreCase = true)) {
                rejectedFileUri = true
                continue
            }
            val displayName = ImportManager.queryDisplayName(this, uri, allowFileUri = false)
                ?.takeIf { it.isNotBlank() } ?: "未命名文件"
            val isImage = mime?.startsWith("image/") == true
            val isPlugin = !isImage && ImportManager.isPluginFile(displayName)
            val kind = when {
                isImage -> "背景图"
                isPlugin -> "插件包 (.xipk)"
                else -> "方案/词库"
            }
            accepted += PendingSharedImport(uri, mime, displayName, kind, isImage, isPlugin)
        }
        if (rejectedFileUri) {
            com.kingzcheung.xime.ui.i18n.UiToast.makeText(
                this@MainActivity,
                "出于安全考虑，已拒绝外部应用的 file:// 文件路径",
                Toast.LENGTH_LONG,
            ).show()
        }
        if (accepted.isNotEmpty()) {
            pendingSharedImports = accepted
        }
    }
    
    private fun importSchema(uri: android.net.Uri) {
        prewarmScope.launch {
            when (val result = ImportManager.import(this@MainActivity, uri, allowFileUri = false)) {
                is ImportManager.ImportResult.Content -> {
                    launch(Dispatchers.Main) {
                        // 同名文件确认在「已安装的方案」页；装好的方案由 ImportManager 自动应用（#340）。
                        val msg = if (result.pendingPackageId != null) "${result.message}：到「已安装的方案」页确认"
                            else result.message
                        com.kingzcheung.xime.ui.i18n.UiToast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                    }
                }
                is ImportManager.ImportResult.Plugin -> {
                    val info = result.pluginInfo
                    if (info?.enabled == true) {
                        com.kingzcheung.xime.plugin.core.runtime.PluginManager.loadEnabledPlugins()
                    }
                    launch(Dispatchers.Main) {
                        val msg = if (info?.enabled == true) {
                            "插件「${info.name}」已更新"
                        } else {
                            "插件「${info?.name.orEmpty()}」已导入（默认未启用，请在插件管理中确认后启用）"
                        }
                        com.kingzcheung.xime.ui.i18n.UiToast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                    }
                }
                is ImportManager.ImportResult.Failed -> {
                    launch(Dispatchers.Main) {
                        com.kingzcheung.xime.ui.i18n.UiToast.makeText(this@MainActivity, "导入失败：${result.reason}", Toast.LENGTH_LONG).show()
                    }
                }
                is ImportManager.ImportResult.Unsupported -> {
                    launch(Dispatchers.Main) {
                        com.kingzcheung.xime.ui.i18n.UiToast.makeText(this@MainActivity, "不支持的文件类型", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    /** 分享图片到 CJ输入法：校验体积与像素尺寸后保存到 rime/themes/，不自动覆盖剪贴板。 */
    private fun importThemeImage(uri: android.net.Uri, mimeType: String) {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            com.kingzcheung.xime.ui.i18n.UiToast.makeText(this@MainActivity, "出于安全考虑，拒绝导入 file:// 图片路径", Toast.LENGTH_LONG).show()
            return
        }
        prewarmScope.launch {
            val result = withContext(Dispatchers.IO) {
                val themesDir = File(SchemaManager.getRimeDir(this@MainActivity), "themes")
                themesDir.mkdirs()
                val ext = when (mimeType) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    else -> "jpg"
                }
                val name = "custom_${System.currentTimeMillis()}.$ext"
                val tmp = File(themesDir, ".$name.tmp")
                val target = File(themesDir, name)
                try {
                    val input = contentResolver.openInputStream(uri) ?: return@withContext null
                    input.use { stream ->
                        tmp.outputStream().use { output ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0L
                            while (true) {
                                val read = stream.read(buf)
                                if (read < 0) break
                                total += read
                                if (total > MAX_SHARED_IMAGE_BYTES) {
                                    throw IllegalArgumentException("图片超过 16 MB 限制")
                                }
                                output.write(buf, 0, read)
                            }
                            if (total == 0L) throw IllegalArgumentException("图片文件为空")
                        }
                    }
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(tmp.absolutePath, opts)
                    if (opts.outWidth !in 1..MAX_SHARED_IMAGE_DIMENSION ||
                        opts.outHeight !in 1..MAX_SHARED_IMAGE_DIMENSION
                    ) {
                        throw IllegalArgumentException("图片尺寸无效或过大")
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    name
                } catch (e: Exception) {
                    tmp.delete()
                    Log.w(TAG, "importThemeImage failed", e)
                    null
                }
            }
            launch(Dispatchers.Main) {
                if (result == null) {
                    com.kingzcheung.xime.ui.i18n.UiToast.makeText(this@MainActivity, "背景图导入失败（支持 16 MB 以内且尺寸不超过 8192 的图片）", Toast.LENGTH_LONG).show()
                } else {
                    importedThemeFileName = result
                }
            }
        }
    }

    /** 生成可在 xime.custom.yaml 中使用的主题配置模板并复制到剪贴板。 */
    private fun copyThemeConfigTemplate(fileName: String) {
        val schemeId = fileName.substringBeforeLast('.')
        val template = """
            color_schemes:
              $schemeId:
                name: "自定义背景 ${schemeId.removePrefix("custom_")}"
                keyboard_background:
                  type: image
                  src: "themes/$fileName"
                  fit: cover
                  overlay_alpha: 0.15
                  overlay_alpha_dark: 0.30
                key_bg_color: 0x8cffffff
                key_bg_color_dark: 0x66000000
                key_text_color: 0x232323
                key_text_color_dark: 0xf2f2f2
                candidate_text_color: 0x232323
                candidate_text_color_dark: 0xf2f2f2
                candidate_selected_text_color: 0xffffff
                candidate_selected_text_color_dark: 0xffffff
        """.trimIndent()
        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("xime theme", template))
    }
}
