package com.kingzcheung.xime.model

import kotlinx.coroutines.*

/** Owned by the application; cancelling a page's await does not cancel its download. */
internal class ModelDownloadQueue(private val scope: CoroutineScope) {
    internal class QueuedDownload(
        val job: Deferred<Unit>,
        private val onUnsubscribe: () -> Unit,
    ) {
        fun unsubscribe() = onUnsubscribe()
    }

    private class Entry(
        @Volatile var onlyIfDefaultPending: Boolean,
        @Volatile var autoCommitGuard: (() -> Boolean)?,
    ) {
        val observers = mutableListOf<(ModelDownloadState) -> Unit>()
        var lastState: ModelDownloadState? = null
        lateinit var job: Deferred<Unit>
    }

    private val jobs = mutableMapOf<String, Entry>()

    fun start(id: String, download: suspend () -> Unit): Deferred<Unit> =
        startObserved(
            id = id,
            onlyIfDefaultPending = false,
            onProgress = null,
        ) { _, _, _ -> download() }.job

    fun startObserved(
        id: String,
        onlyIfDefaultPending: Boolean,
        onProgress: ((ModelDownloadState) -> Unit)?,
        autoCommitGuard: (() -> Boolean)? = null,
        download: suspend (emit: (ModelDownloadState) -> Unit, isDefaultOnly: () -> Boolean, canCommit: () -> Boolean) -> Unit,
    ): QueuedDownload {
        val existingSnapshot: Pair<Entry, ModelDownloadState?>?
        val entry: Entry
        synchronized(this) {
            val current = jobs[id]?.takeUnless { it.job.isCompleted }
            if (current != null) {
                if (!onlyIfDefaultPending) {
                    val wasDefaultOnly = current.onlyIfDefaultPending
                    current.onlyIfDefaultPending = false
                    if (autoCommitGuard == null) {
                        current.autoCommitGuard = null
                    } else if (wasDefaultOnly) {
                        current.autoCommitGuard = autoCommitGuard
                    }
                }
                if (onProgress != null) current.observers.add(onProgress)
                entry = current
                existingSnapshot = current to current.lastState
            } else {
                val created = Entry(onlyIfDefaultPending, autoCommitGuard)
                if (onProgress != null) created.observers.add(onProgress)
                val emit: (ModelDownloadState) -> Unit = { state ->
                    val targets = synchronized(this) {
                        created.lastState = state
                        created.observers.toList()
                    }
                    targets.forEach { observer ->
                        runCatching { observer(state) }
                    }
                }
                val job = scope.async(start = CoroutineStart.LAZY) {
                    download(emit, { created.onlyIfDefaultPending }) { created.autoCommitGuard?.invoke() ?: true }
                }
                created.job = job
                jobs[id] = created
                job.invokeOnCompletion {
                    synchronized(this) {
                        if (jobs[id] === created) jobs.remove(id)
                    }
                }
                job.start()
                entry = created
                existingSnapshot = null
            }
        }
        val replayState = existingSnapshot?.second
        if (onProgress != null && replayState != null) {
            runCatching { onProgress(replayState) }
        }
        return QueuedDownload(entry.job) {
            if (onProgress != null) {
                synchronized(this) {
                    entry.observers.removeAll { it === onProgress }
                }
            }
        }
    }
}
