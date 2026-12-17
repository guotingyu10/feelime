package com.feelime.ime

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyHapticsTest {
    @Test fun xiaomiFamilyUsesSystemKeyboardEffect() {
        assertTrue(KeyHaptics.usesSystemKeyboardEffect("Xiaomi"))
        assertTrue(KeyHaptics.usesSystemKeyboardEffect("xiaomi"))
        assertTrue(KeyHaptics.usesSystemKeyboardEffect(" Redmi "))
        assertTrue(KeyHaptics.usesSystemKeyboardEffect("POCO"))
    }

    @Test fun otherManufacturersKeepRawWaveform() {
        listOf("OPPO", "OnePlus", "vivo", "samsung", "HUAWEI", "Google", "", null)
            .forEach { assertFalse(KeyHaptics.usesSystemKeyboardEffect(it)) }
    }

    @Test fun strengthMapsToSystemPresetHaptics() {
        // 与 HyperOS 光标移动工具一致：弱/中/强 = 三种系统预设触感。
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, KeyHaptics.feedbackConstant(0))
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, KeyHaptics.feedbackConstant(1))
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, KeyHaptics.feedbackConstant(2))
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, KeyHaptics.feedbackConstant(-1))
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, KeyHaptics.feedbackConstant(99))
    }
}
