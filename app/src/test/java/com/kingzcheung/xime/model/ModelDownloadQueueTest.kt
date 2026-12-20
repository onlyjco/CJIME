package com.kingzcheung.xime.model

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelDownloadQueueTest {
    @Test fun leavingPageDoesNotCancelDownloadAndReturningReusesIt() = runTest {
        val queue = ModelDownloadQueue(backgroundScope)
        var installs = 0
        val task = queue.start("model") { delay(500); installs++ }
        val page = launch { task.await() }
        runCurrent(); page.cancelAndJoin()
        assertFalse(task.isCancelled)
        assertSame(task, queue.start("model") { fail("duplicate download") })
        advanceTimeBy(600); runCurrent()
        assertEquals(1, installs)
        assertTrue(task.isCompleted)
    }

    @Test fun joiningObserverGetsLastStateUpgradeIntentAndIsolatesErrors() = runTest {
        val queue = ModelDownloadQueue(backgroundScope)
        val firstStates = mutableListOf<ModelDownloadState>()
        val secondStates = mutableListOf<ModelDownloadState>()
        val gate = CompletableDeferred<Unit>()
        var defaultOnlyWhenFinishing = true

        var canCommitWhenFinishing = false
        val first = queue.startObserved(
            id = "sensevoice:v1",
            onlyIfDefaultPending = true,
            onProgress = { state ->
                firstStates += state
                if (state is ModelDownloadState.Downloading && state.progress > 0.5f) {
                    error("broken observer must not abort download")
                }
            },
            autoCommitGuard = { false },
        ) { emit, isDefaultOnly, canCommit ->
            emit(ModelDownloadState.Downloading(0.6f, 60L, 100L))
            gate.await()
            defaultOnlyWhenFinishing = isDefaultOnly()
            canCommitWhenFinishing = canCommit()
            emit(ModelDownloadState.Complete)
        }

        runCurrent()
        val second = queue.startObserved(
            id = "sensevoice:v1",
            onlyIfDefaultPending = false,
            onProgress = { secondStates += it },
        ) { _, _, _ -> fail("must reuse active task") }

        assertSame(first.job, second.job)
        assertEquals(listOf(ModelDownloadState.Downloading(0.6f, 60L, 100L)), secondStates)

        first.unsubscribe()
        gate.complete(Unit)
        second.job.await()
        second.unsubscribe()

        assertFalse(defaultOnlyWhenFinishing)
        assertTrue(canCommitWhenFinishing)
        assertEquals(ModelDownloadState.Complete, secondStates.last())
        assertEquals(1, firstStates.size)
    }

    @Test fun nonRetryableLocalErrorMatchesDiskFullCauses() {
        assertTrue(isNonRetryableLocalError(java.io.IOException("ENOSPC: No space left on device")))
        assertTrue(isNonRetryableLocalError(java.io.IOException("Read-only file system (EROFS)")))
        assertFalse(isNonRetryableLocalError(java.net.SocketTimeoutException("timed out")))
    }

    @Test fun autoUpdaterJoiningDefaultPendingTaskPreservesMeteredGuard() = runTest {
        val queue = ModelDownloadQueue(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        var canCommitWhenFinishing = true
        var defaultOnlyWhenFinishing = true

        val first = queue.startObserved(
            id = "sensevoice:v2",
            onlyIfDefaultPending = true,
            onProgress = null,
            autoCommitGuard = null,
        ) { _, isDefaultOnly, canCommit ->
            gate.await()
            defaultOnlyWhenFinishing = isDefaultOnly()
            canCommitWhenFinishing = canCommit()
        }

        runCurrent()
        val second = queue.startObserved(
            id = "sensevoice:v2",
            onlyIfDefaultPending = false,
            onProgress = null,
            autoCommitGuard = { false },
        ) { _, _, _ -> fail("must reuse active task") }

        assertSame(first.job, second.job)
        gate.complete(Unit)
        second.job.await()

        assertFalse(defaultOnlyWhenFinishing)
        assertFalse(canCommitWhenFinishing)
    }
}
