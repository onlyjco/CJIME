package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionEditHostTest {
    @Test fun dispatchesHandlersOnlyWhileSessionMatches() {
        var session = 10L
        val host = CompositionEditHost { session }
        val log = mutableListOf<String>()

        host.attach(
            CompositionEditHost.Registration(
                sessionId = 10L,
                onPreeditKeyInput = { log += "key:$it"; true },
                onPreeditCursorMove = { log += "cursor:$it"; true },
                onDismissPreeditEditor = { log += "dismiss" },
                onExitPreeditEditor = { log += "exit" },
                onSentenceGlideCode = { log += "glide:$it"; true },
                onSentenceHorizontalDelete = { log += "hdel" },
                onCommitFirstStrokeCandidateForSymbol = { log += "stroke"; true },
            )
        )

        assertTrue(host.isInterceptingKeys)
        assertTrue(host.hasActiveEditor)
        assertTrue(host.isInSentenceEdit)
        assertTrue(host.handleKeyInput("a"))
        assertTrue(host.handleCursorMove("preedit_cursor:-1"))
        assertTrue(host.handleSentenceGlide("ni"))
        assertTrue(host.commitFirstStrokeCandidateForSymbol())
        host.sentenceHorizontalDeleteHandler()?.invoke()
        host.exit()
        host.dismiss()
        assertEquals(listOf("key:a", "cursor:preedit_cursor:-1", "glide:ni", "stroke", "hdel", "exit", "dismiss"), log)

        // Switching editor session immediately invalidates old closures even before Compose onDispose runs.
        session = 11L
        log.clear()
        assertFalse(host.isInterceptingKeys)
        assertFalse(host.hasActiveEditor)
        assertFalse(host.isInSentenceEdit)
        assertFalse(host.handleKeyInput("b"))
        assertFalse(host.handleCursorMove("preedit_cursor:1"))
        assertFalse(host.handleSentenceGlide("hao"))
        assertFalse(host.commitFirstStrokeCandidateForSymbol())
        assertNull(host.sentenceHorizontalDeleteHandler())
        host.exit()
        host.dismiss()
        assertTrue(log.isEmpty())

        // Attaching a stale registration from session 10 is refused while session 11 is active.
        host.attach(CompositionEditHost.Registration(sessionId = 10L, onPreeditKeyInput = { true }))
        assertFalse(host.isInterceptingKeys)
    }

    @Test fun clearIfSessionChangedDropsOldRegistration() {
        var session = 5L
        val host = CompositionEditHost { session }
        host.attach(CompositionEditHost.Registration(sessionId = 5L, onDismissPreeditEditor = {}))
        assertTrue(host.hasActiveEditor)

        host.clearIfSessionChanged(5L)
        assertTrue(host.hasActiveEditor)

        host.clearIfSessionChanged(6L)
        // Even if session stayed 5, the explicit clear dropped it.
        assertFalse(host.hasActiveEditor)
    }
}
