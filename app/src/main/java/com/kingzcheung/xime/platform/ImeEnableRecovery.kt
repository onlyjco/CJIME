package com.kingzcheung.xime.platform

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.kingzcheung.xime.MainActivity
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.i18n.UiToast
import com.kingzcheung.xime.util.FileLogger

/**
 * 桌面图标长按「找回键盘」快捷方式与输入法被移出启用列表检测。
 * 未启用时直跳系统输入法设置页，已启用时直接弹出系统输入法选择器。
 */
internal object ImeEnableRecovery {
    private const val TAG = "ImeEnableRecovery"
    private const val SHORTCUT_ID = "restore_keyboard"
    private const val PREF_LAST_KNOWN_ENABLED = "ime_last_known_enabled"
    const val ACTION_RESTORE_KEYBOARD = "com.kingzcheung.xime.action.RESTORE_KEYBOARD"

    internal fun wasUnexpectedlyDisabled(previouslyEnabled: Boolean, currentlyEnabled: Boolean): Boolean =
        previouslyEnabled && !currentlyEnabled

    internal fun formatRemovedLog(deviceLabel: String, statusReport: String): String =
        "输入法被移出系统启用列表 | device=$deviceLabel | $statusReport"

    internal fun buildRestoreIntent(packageName: String): Intent =
        Intent(ACTION_RESTORE_KEYBOARD)
            .setClassName(packageName, MainActivity::class.java.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun isPackageEnabled(context: Context): Boolean? {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return null
        return runCatching {
            imm.enabledInputMethodList.any { it.packageName == context.packageName }
        }.getOrNull()
    }

    private fun statusSummary(context: Context): String {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return "no_imm"
        val enabled = runCatching {
            imm.enabledInputMethodList.map { it.packageName }
        }.getOrDefault(emptyList())
        val defaultIme = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull().orEmpty()
        return "enabledCount=${enabled.size} listed=${context.packageName in enabled} default=$defaultIme"
    }

    /** 检查当前启用状态，若从已启用掉为未启用则记录日志，并刷新上次已知状态。 */
    fun recordAndCheck(context: Context) {
        val enabled = isPackageEnabled(context) ?: return
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val wasEnabled = prefs.getBoolean(PREF_LAST_KNOWN_ENABLED, false)
        if (wasUnexpectedlyDisabled(wasEnabled, enabled)) {
            FileLogger.w(TAG, formatRemovedLog(android.os.Build.MODEL.orEmpty(), statusSummary(context)))
        }
        if (wasEnabled != enabled) {
            prefs.edit().putBoolean(PREF_LAST_KNOWN_ENABLED, enabled).apply()
        }
    }

    /** 发布长按桌面图标快捷方式「找回键盘」。 */
    fun publishRestoreShortcut(context: Context) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val label = runCatching { context.getString(R.string.shortcut_restore_keyboard) }.getOrDefault("找回键盘")
        val shortcut = ShortcutInfo.Builder(context, SHORTCUT_ID)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(buildRestoreIntent(context.packageName))
            .build()
        runCatching {
            val existing = manager.dynamicShortcuts.orEmpty().any { it.id == SHORTCUT_ID }
            if (existing) manager.updateShortcuts(listOf(shortcut))
            else manager.addDynamicShortcuts(listOf(shortcut))
        }.onFailure { FileLogger.w(TAG, "publishRestoreShortcut failed: ${it.message}") }
    }

    internal enum class RestoreResult { NONE, OPENED_SETTINGS, PICKER_PENDING }

    private var pendingPickerActivity: java.lang.ref.WeakReference<Activity>? = null

    /** 处理从「找回键盘」快捷方式进入：未启用跳系统输入法设置（由调用方直接退出避免闪设置页），已启用等窗口获焦后弹出输入法选择器。 */
    fun handleRestoreShortcut(activity: Activity, intent: Intent?): RestoreResult {
        if (intent?.action != ACTION_RESTORE_KEYBOARD) return RestoreResult.NONE
        intent.action = null
        recordAndCheck(activity)
        val enabled = isPackageEnabled(activity) == true
        if (!enabled) {
            pendingPickerActivity = null
            UiToast.makeText(activity, "请在系统设置中重新勾选 CJ输入法", Toast.LENGTH_LONG).show()
            runCatching {
                activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }.onFailure { FileLogger.w(TAG, "open input method settings failed", it) }
            return RestoreResult.OPENED_SETTINGS
        }
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (imm == null) {
            pendingPickerActivity = null
            runCatching { activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            return RestoreResult.OPENED_SETTINGS
        }
        if (activity.hasWindowFocus()) {
            pendingPickerActivity = null
            activity.window?.decorView?.post { showPicker(activity) }
        } else {
            pendingPickerActivity = java.lang.ref.WeakReference(activity)
        }
        return RestoreResult.PICKER_PENDING
    }

    /** 窗口获得焦点后再弹系统输入法选择器，避免冷启动 onCreate 期间被 HyperOS/Android 吞掉或闪一下盖掉。 */
    fun onWindowFocusChanged(activity: Activity, hasFocus: Boolean) {
        if (!hasFocus) return
        val pending = pendingPickerActivity?.get() ?: run {
            pendingPickerActivity = null
            return
        }
        if (pending !== activity) return
        pendingPickerActivity = null
        activity.window?.decorView?.post { showPicker(activity) }
    }

    private fun showPicker(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        runCatching { imm.showInputMethodPicker() }
            .onFailure { FileLogger.w(TAG, "showInputMethodPicker failed", it) }
    }
}
