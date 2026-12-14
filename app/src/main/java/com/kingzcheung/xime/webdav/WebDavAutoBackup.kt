package com.kingzcheung.xime.webdav

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * WebDAV 定时自动备份调度与配置（基于系统原生 [JobScheduler]，零额外依赖、不拖慢输入法冷启动）。
 *
 * - 备份频率、仅 Wi-Fi 约束、自动保留份数和上次执行结果均保存在本机 `webdav_sync` 中（不进备份包）。
 * - 自动备份使用独立前缀 `CJIME自动备份-yyyy-MM-dd-HHmmss.zip`，按保留份数只轮转清理旧自动备份，不动手动备份。
 * - 内容沿用「云端备份」页的 4 个勾选项，并自动剥离 WebDAV 账号密码与在线语音 API 密钥。
 */
object WebDavAutoBackup {
    internal const val JOB_ID = 0x5744424B // "WDBK"
    private const val KEY_INTERVAL = "auto_backup_interval"
    private const val KEY_WIFI_ONLY = "auto_backup_wifi_only"
    private const val KEY_KEEP_COUNT = "auto_backup_keep_count"
    private const val KEY_LAST_TIME_MS = "auto_backup_last_time_ms"
    private const val KEY_LAST_SUCCESS = "auto_backup_last_success"
    private const val KEY_LAST_DETAIL = "auto_backup_last_detail"

    val KEEP_COUNT_CHOICES = listOf(3, 5, 10, 0)
    const val DEFAULT_KEEP_COUNT = 5

    enum class Interval(val id: String, val label: String, val periodMs: Long) {
        OFF("off", "关闭", 0L),
        DAILY("daily", "每天", 24L * 60L * 60L * 1000L),
        EVERY_3_DAYS("every_3_days", "每 3 天", 3L * 24L * 60L * 60L * 1000L),
        WEEKLY("weekly", "每周", 7L * 24L * 60L * 60L * 1000L);

        companion object {
            fun fromId(raw: String?): Interval = entries.firstOrNull { it.id == raw } ?: OFF
        }
    }

    data class ScheduleConfig(
        val interval: Interval = Interval.OFF,
        val wifiOnly: Boolean = true,
        val keepCount: Int = DEFAULT_KEEP_COUNT,
    )

    data class LastRunStatus(
        val timestampMs: Long = 0L,
        val success: Boolean = false,
        val detail: String = "",
    )

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(WebDav.PREFS, Context.MODE_PRIVATE)

    fun loadConfig(context: Context): ScheduleConfig {
        val p = prefs(context)
        val rawKeep = p.getInt(KEY_KEEP_COUNT, DEFAULT_KEEP_COUNT)
        return ScheduleConfig(
            interval = Interval.fromId(p.getString(KEY_INTERVAL, null)),
            wifiOnly = p.getBoolean(KEY_WIFI_ONLY, true),
            keepCount = if (rawKeep in KEEP_COUNT_CHOICES) rawKeep else DEFAULT_KEEP_COUNT,
        )
    }

    fun saveConfig(context: Context, config: ScheduleConfig) {
        val normalizedKeep = if (config.keepCount in KEEP_COUNT_CHOICES) config.keepCount else DEFAULT_KEEP_COUNT
        prefs(context).edit()
            .putString(KEY_INTERVAL, config.interval.id)
            .putBoolean(KEY_WIFI_ONLY, config.wifiOnly)
            .putInt(KEY_KEEP_COUNT, normalizedKeep)
            .apply()
        syncSchedule(context)
    }

    fun loadLastRun(context: Context): LastRunStatus {
        val p = prefs(context)
        return LastRunStatus(
            timestampMs = p.getLong(KEY_LAST_TIME_MS, 0L),
            success = p.getBoolean(KEY_LAST_SUCCESS, false),
            detail = p.getString(KEY_LAST_DETAIL, "").orEmpty(),
        )
    }

    internal fun recordLastRun(context: Context, success: Boolean, detail: String, nowMs: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putLong(KEY_LAST_TIME_MS, nowMs)
            .putBoolean(KEY_LAST_SUCCESS, success)
            .putString(KEY_LAST_DETAIL, detail)
            .apply()
    }

    /** 同步系统 [JobScheduler]：配置未变且任务已存在时不重排，避免应用冷启动重置周期计时。 */
    fun syncSchedule(context: Context) {
        val app = context.applicationContext ?: context
        val scheduler = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val cfg = loadConfig(app)
        if (cfg.interval == Interval.OFF || !WebDav.isConfigured(app)) {
            runCatching { scheduler.cancel(JOB_ID) }
            return
        }
        val desiredNetwork = if (cfg.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        val existing = runCatching { scheduler.getPendingJob(JOB_ID) }.getOrNull()
        if (existing != null &&
            existing.intervalMillis == cfg.interval.periodMs &&
            existing.networkType == desiredNetwork
        ) {
            return
        }
        val builder = JobInfo.Builder(JOB_ID, ComponentName(app, WebDavAutoBackupJobService::class.java))
            .setPeriodic(cfg.interval.periodMs)
            .setRequiredNetworkType(desiredNetwork)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setRequiresBatteryNotLow(true)
        }
        runCatching { scheduler.schedule(builder.build()) }
    }

    /** 在后台线程执行一次自动备份并按保留份数清理旧自动备份。 */
    fun runAutoBackupNow(context: Context): Result<String> {
        val app = context.applicationContext ?: context
        if (!WebDav.isConfigured(app)) {
            return Result.failure(IllegalStateException("未配置 WebDAV 账号"))
        }
        val cfg = loadConfig(app)
        val settings = SettingsPreferences.getPrefsPublic(app)
        val includePersonal = settings.getBoolean("backup_include_personal", false)
        val includeClipboardHistory = settings.getBoolean("backup_include_clipboard_history", false)
        val includeAppearanceMedia = settings.getBoolean("backup_include_appearance_media", true)
        val includeCellDictionaries = settings.getBoolean("backup_include_cell_dictionaries", true)
        return runCatching {
            val uploadedName = WebDavBackup.upload(
                context = app,
                includePersonal = includePersonal,
                includeClipboardHistory = includeClipboardHistory,
                includeAppearanceMedia = includeAppearanceMedia,
                includeCellDictionaries = includeCellDictionaries,
                targetName = WebDavBackup.autoFileName(),
            )
            if (cfg.keepCount > 0) {
                runCatching { WebDavBackup.pruneOldAutoBackups(app, cfg.keepCount) }
            }
            recordLastRun(app, success = true, detail = uploadedName)
            uploadedName
        }.onFailure { err ->
            recordLastRun(app, success = false, detail = err.message ?: err.javaClass.simpleName)
        }
    }
}
