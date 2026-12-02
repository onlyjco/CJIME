package com.kingzcheung.xime.clipboard

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ClipboardOnboardingDefaultsTest {

    @Test
    fun freshInstallSeedsOnceAndNeverRegeneratesAfterDeletion() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 升级场景（未触发 markFreshInstall）：绝不注入引导内容。
        assertTrue(ClipboardOnboardingDefaults.consumeClipboardSeed(context, isCurrentlyEmpty = true).isEmpty())
        assertTrue(ClipboardOnboardingDefaults.consumeFavoritesSeed(context, isCurrentlyEmpty = true).isEmpty())

        // 新装场景：剪贴板与常用语各返回一次，再次消费（哪怕列表已被清空）返回空。
        ClipboardOnboardingDefaults.markFreshInstall(context)
        assertEquals(
            ClipboardOnboardingDefaults.CLIPBOARD_TIPS,
            ClipboardOnboardingDefaults.consumeClipboardSeed(context, isCurrentlyEmpty = true),
        )
        assertEquals(
            ClipboardOnboardingDefaults.FAVORITE_TIPS,
            ClipboardOnboardingDefaults.consumeFavoritesSeed(context, isCurrentlyEmpty = true),
        )
        assertTrue(ClipboardOnboardingDefaults.consumeClipboardSeed(context, isCurrentlyEmpty = true).isEmpty())
        assertTrue(ClipboardOnboardingDefaults.consumeFavoritesSeed(context, isCurrentlyEmpty = true).isEmpty())
    }

    @Test
    fun nonEmptyStoreConsumesPendingFlagWithoutInjecting() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        ClipboardOnboardingDefaults.markFreshInstall(context)

        assertTrue(ClipboardOnboardingDefaults.consumeClipboardSeed(context, isCurrentlyEmpty = false).isEmpty())
        assertTrue(ClipboardOnboardingDefaults.consumeFavoritesSeed(context, isCurrentlyEmpty = false).isEmpty())
        // 标记已消费，后续即使变空也不再补种。
        assertTrue(ClipboardOnboardingDefaults.consumeClipboardSeed(context, isCurrentlyEmpty = true).isEmpty())
        assertTrue(ClipboardOnboardingDefaults.consumeFavoritesSeed(context, isCurrentlyEmpty = true).isEmpty())
    }
}
