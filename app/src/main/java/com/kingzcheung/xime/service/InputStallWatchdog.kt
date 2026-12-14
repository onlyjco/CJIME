package com.kingzcheung.xime.service

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.kingzcheung.xime.util.FileLogger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/**
 * One outstanding heartbeat while an editor is actively processing input, deployment, or focus changes;
 * parks with zero main-thread posts once idle beyond [idleWindowMs] or when screen is non-interactive.
 * Records stacks, never input text.
 */
internal class InputStallWatchdog(
    private val scope: CoroutineScope,
    private val main: Handler,
    private val isInteractive: () -> Boolean = { true },
    private val idleWindowMs: Long = DEFAULT_IDLE_WINDOW_MS,
    private val worker: () -> Thread?,
) {
    private var job: Job? = null
    private val activity = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var activeUntilMs = 0L

    fun notifyActivity() {
        activeUntilMs = SystemClock.uptimeMillis() + idleWindowMs
        activity.trySend(Unit)
    }

    fun start() {
        notifyActivity()
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val now = SystemClock.uptimeMillis()
                if (!isInteractive() || now >= activeUntilMs) {
                    activity.receive()
                    continue
                }
                val answered = AtomicBoolean()
                val requested = SystemClock.uptimeMillis()
                if (!main.post { answered.set(true) }) break
                var reported = false
                while (isActive && !answered.get()) {
                    delay(250)
                    val elapsed = SystemClock.uptimeMillis() - requested
                    if (!answered.get() && !reported && elapsed >= 1000) {
                        reported = true
                        fun stack(thread: Thread?) = thread?.stackTrace?.take(24)?.joinToString("\n") ?: "unavailable"
                        FileLogger.w("InputLatency", "main_unresponsive_ms=$elapsed\nmain:\n${stack(Looper.getMainLooper().thread)}\ninput_worker:\n${stack(worker())}")
                    }
                }
                delay(250)
            }
        }
    }

    fun stop() { job?.cancel(); job = null }

    companion object {
        internal const val DEFAULT_IDLE_WINDOW_MS = 5_000L
    }
}
