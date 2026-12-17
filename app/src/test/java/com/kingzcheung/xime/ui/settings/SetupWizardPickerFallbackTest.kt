package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import com.kingzcheung.xime.platform.DeviceVendor

/** OriginOS 6 用户反馈：第 3 步的系统输入法选择框只剩「取消」。只有 vivo / iQOO 换成去系统设置。 */
class SetupWizardPickerFallbackTest {
    @Test fun vivoAndIqooUseSystemSettings() {
        assertNotNull(imePickerFallbackHint(DeviceVendor.of("vivo", "vivo")))
        assertNotNull(imePickerFallbackHint(DeviceVendor.of("vivo", "iQOO")))
        assertNotNull(imePickerFallbackHint(DeviceVendor.of("VIVO", "")))
    }

    @Test fun otherRomsKeepThePicker() {
        listOf("samsung" to "samsung", "Xiaomi" to "Redmi", "HUAWEI" to "HONOR", "OPPO" to "OnePlus", "Google" to "google", "" to "")
            .forEach { (m, b) -> assertNull("$m/$b", imePickerFallbackHint(DeviceVendor.of(m, b))) }
    }

    @Test fun wizardHeightAndBottomLiftPresetsRoundTripAndClamp() {
        assertEquals(5, SETUP_WIZARD_PAGE_COUNT)
        val bounds = 200..360
        val defaultHeight = 280
        assertEquals(254, wizardHeightDpForPreset(WizardHeightPreset.COMPACT, defaultHeight, bounds))
        assertEquals(280, wizardHeightDpForPreset(WizardHeightPreset.STANDARD, defaultHeight, bounds))
        assertEquals(306, wizardHeightDpForPreset(WizardHeightPreset.COMFORTABLE, defaultHeight, bounds))
        assertEquals(200, wizardHeightDpForPreset(WizardHeightPreset.COMPACT, 210, bounds))
        assertEquals(360, wizardHeightDpForPreset(WizardHeightPreset.COMFORTABLE, 350, bounds))

        assertEquals(WizardHeightPreset.COMPACT, resolveWizardHeightPreset(254, defaultHeight))
        assertEquals(WizardHeightPreset.STANDARD, resolveWizardHeightPreset(280, defaultHeight))
        assertEquals(WizardHeightPreset.COMFORTABLE, resolveWizardHeightPreset(306, defaultHeight))

        assertEquals(WizardBottomLiftPreset.FLUSH, resolveWizardBottomLiftPreset(0))
        assertEquals(WizardBottomLiftPreset.STANDARD, resolveWizardBottomLiftPreset(28))
        assertEquals(WizardBottomLiftPreset.HIGH, resolveWizardBottomLiftPreset(44))
    }
}
