package com.kingzcheung.xime.platform

import com.kingzcheung.xime.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Application
import androidx.test.core.app.ApplicationProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImeEnableRecoveryTest {
    @Test fun detectsOnlyEnabledToDisabledTransition() {
        assertTrue(ImeEnableRecovery.wasUnexpectedlyDisabled(previouslyEnabled = true, currentlyEnabled = false))
        assertFalse(ImeEnableRecovery.wasUnexpectedlyDisabled(previouslyEnabled = false, currentlyEnabled = false))
        assertFalse(ImeEnableRecovery.wasUnexpectedlyDisabled(previouslyEnabled = false, currentlyEnabled = true))
        assertFalse(ImeEnableRecovery.wasUnexpectedlyDisabled(previouslyEnabled = true, currentlyEnabled = true))
    }

    @Test fun removedLogIncludesDeviceAndStatusReport() {
        val line = ImeEnableRecovery.formatRemovedLog("Xiaomi HyperOS 2", "listed=false default=other")
        assertTrue(line.contains("移出系统启用列表"))
        assertTrue(line.contains("Xiaomi HyperOS 2"))
        assertTrue(line.contains("listed=false default=other"))
    }

    @Test fun restoreIntentTargetsMainActivityWithRestoreAction() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = ImeEnableRecovery.buildRestoreIntent(app.packageName)
        assertEquals(ImeEnableRecovery.ACTION_RESTORE_KEYBOARD, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(app.packageName, intent.component?.packageName)
    }

    @Test fun nonRestoreIntentIsIgnored() {
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).get()
        assertEquals(
            ImeEnableRecovery.RestoreResult.NONE,
            ImeEnableRecovery.handleRestoreShortcut(activity, android.content.Intent(android.content.Intent.ACTION_MAIN)),
        )
    }
}
