package com.kingzcheung.xime.webdav

import android.app.job.JobParameters
import android.app.job.JobService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 系统原生 [JobService] 承载的 WebDAV 定时自动备份任务。
 * 全程在 [Dispatchers.IO] 执行，不影响输入法主线程。
 */
class WebDavAutoBackupJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val cfg = WebDavAutoBackup.loadConfig(applicationContext)
        if (cfg.interval == WebDavAutoBackup.Interval.OFF || !WebDav.isConfigured(applicationContext)) {
            WebDavAutoBackup.syncSchedule(applicationContext)
            return false
        }
        runningJob?.cancel()
        runningJob = serviceScope.launch {
            val result = WebDavAutoBackup.runAutoBackupNow(applicationContext)
            jobFinished(params, result.isFailure)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        runningJob?.cancel()
        runningJob = null
        return true
    }
}
