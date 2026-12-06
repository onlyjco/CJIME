package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePillResumeTest {
    private val wechat = "com.tencent.mm"

    @Test fun `only sending or leaving the field from the user's own bar arms resuming`() {
        val arms = VoiceSessionEnd.entries.filter { voicePillResumeArmsAfter(it, pillByUser = true, enabled = true) }.toSet()
        assertEquals(
            setOf(
                VoiceSessionEnd.FIELD_CLEARED,
                VoiceSessionEnd.FOCUS_LEAVES,
                VoiceSessionEnd.FOCUS_TO_OTHER_FIELD,
                VoiceSessionEnd.COLLAPSE_BUTTON,
                VoiceSessionEnd.APP_HIDES_KEYBOARD,
                VoiceSessionEnd.BACK_KEY,
            ),
            arms,
        )
    }

    @Test fun `a bar the app made, or the setting off, never arms`() {
        for (end in VoiceSessionEnd.entries) {
            assertFalse(end.name, voicePillResumeArmsAfter(end, pillByUser = false, enabled = true))
            assertFalse(end.name, voicePillResumeArmsAfter(end, pillByUser = true, enabled = false))
        }
    }

    @Test fun `resumes only in the same app within the window`() {
        val mark = VoicePillResumeMark(wechat, atMs = 1_000L)
        assertTrue(voicePillResumeApplies(mark, wechat, nowMs = 1_000L + 60_000L))
        assertTrue(voicePillResumeApplies(mark, wechat, nowMs = 1_000L + VOICE_PILL_RESUME_WINDOW_MS))
        assertFalse("too late", voicePillResumeApplies(mark, wechat, nowMs = 1_000L + VOICE_PILL_RESUME_WINDOW_MS + 1))
        assertFalse("other app", voicePillResumeApplies(mark, "com.android.chrome", nowMs = 2_000L))
        assertFalse("no field", voicePillResumeApplies(mark, null, nowMs = 2_000L))
        assertFalse("never armed", voicePillResumeApplies(null, wechat, nowMs = 2_000L))
        assertFalse("clock went back", voicePillResumeApplies(mark, wechat, nowMs = 500L))
    }

    @Test fun `password fields, fields without voice, calls and missing permission keep the mic off`() {
        assertTrue(voicePillResumeFieldAllows(sensitive = false, locksNativeInput = false, inCall = false, hasMicPermission = true))
        assertFalse(voicePillResumeFieldAllows(sensitive = true, locksNativeInput = false, inCall = false, hasMicPermission = true))
        assertFalse(voicePillResumeFieldAllows(sensitive = false, locksNativeInput = true, inCall = false, hasMicPermission = true))
        assertFalse(voicePillResumeFieldAllows(sensitive = false, locksNativeInput = false, inCall = true, hasMicPermission = true))
        assertFalse(voicePillResumeFieldAllows(sensitive = false, locksNativeInput = false, inCall = false, hasMicPermission = false))
    }

    @Test fun `interrupt package prefers active session package and falls back cleanly`() {
        assertEquals("com.tencent.mm", resolveVoicePillInterruptPackage("com.tencent.mm", "com.tencent.mobileqq"))
        assertEquals("com.tencent.mm", resolveVoicePillInterruptPackage(null, "com.tencent.mm"))
        assertEquals("com.tencent.mm", resolveVoicePillInterruptPackage("", "com.tencent.mm"))
        assertEquals(null, resolveVoicePillInterruptPackage(null, ""))
    }

    @Test fun `communication audio mode retries only while other guards pass and within retry cap`() {
        assertTrue(voicePillShouldRetryForAudioMode(sensitive = false, locksNativeInput = false, inCommunicationMode = true, hasMicPermission = true, retriesUsed = 0))
        assertTrue(voicePillShouldRetryForAudioMode(sensitive = false, locksNativeInput = false, inCommunicationMode = true, hasMicPermission = true, retriesUsed = VOICE_PILL_AUDIO_MODE_RETRY_MAX - 1))
        assertFalse("cap reached", voicePillShouldRetryForAudioMode(sensitive = false, locksNativeInput = false, inCommunicationMode = true, hasMicPermission = true, retriesUsed = VOICE_PILL_AUDIO_MODE_RETRY_MAX))
        assertFalse("not communication mode", voicePillShouldRetryForAudioMode(sensitive = false, locksNativeInput = false, inCommunicationMode = false, hasMicPermission = true, retriesUsed = 0))
        assertFalse("sensitive field", voicePillShouldRetryForAudioMode(sensitive = true, locksNativeInput = false, inCommunicationMode = true, hasMicPermission = true, retriesUsed = 0))
        assertFalse("no mic permission", voicePillShouldRetryForAudioMode(sensitive = false, locksNativeInput = false, inCommunicationMode = true, hasMicPermission = false, retriesUsed = 0))
    }

    @Test fun `unlimited resume survives hours of idle and works across apps`() {
        val mark = VoicePillResumeMark(wechat, atMs = 1_000L)
        val hoursLater = 1_000L + 6L * 60L * 60L * 1_000L
        assertTrue(voicePillResumeApplies(mark, wechat, nowMs = hoursLater, unlimited = true))
        assertTrue(voicePillResumeApplies(mark, "com.android.chrome", nowMs = hoursLater, unlimited = true))
        assertTrue(voicePillResumeApplies(VoicePillResumeMark("", atMs = 0L), "com.android.chrome", nowMs = hoursLater, unlimited = true))
        assertFalse("still requires active editor package", voicePillResumeApplies(mark, null, nowMs = hoursLater, unlimited = true))
        assertFalse("still requires armed mark", voicePillResumeApplies(null, wechat, nowMs = hoursLater, unlimited = true))
    }
}
