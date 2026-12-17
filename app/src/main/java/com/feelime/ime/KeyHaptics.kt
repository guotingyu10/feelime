package com.feelime.ime

import android.view.HapticFeedbackConstants
import java.util.Locale

/** 按键触感通道选择（HyperOS 适配）。
 *
 * 小米/红米/POCO 的 HyperOS 对 View 预设触感语义有系统级映射：直接调用
 * [View.performHapticFeedback][android.view.View.performHapticFeedback] 并
 * 传入系统常量，波形、强度缩放与系统开关都由 HyperOS 决定，手感与系统
 * 键盘一致。参考实现：phoneeditor 的 `vibrateCaretKey`（光标移动工具）。
 *
 * 关键是**不要**传 FLAG_IGNORE_GLOBAL_SETTING / FLAG_IGNORE_VIEW_SETTING：
 * 这两个标志会绕过系统设置，HyperOS 上反而拿不到键盘系统震动。
 *
 * 其他 ROM 保持自播短波形：ColorOS/Android 14+ 的 View 触感通道会被
 * 系统「触摸振动」总开关静默（见 FeelimeService 的既有说明），不能因为
 * HyperOS 的适配把已验证的降级路径改坏。 */
object KeyHaptics {
    private val xiaomiManufacturers = setOf("xiaomi", "redmi", "poco")

    fun usesSystemKeyboardEffect(manufacturer: String?): Boolean =
        manufacturer?.trim()?.lowercase(Locale.ROOT) in xiaomiManufacturers

    /** 把本项目的弱/中/强三档映射到系统预设触感，与 HyperOS 原生手段对齐：
     *  弱 = CLOCK_TICK（极轻滴答）、中 = KEYBOARD_TAP（键帽轻触）、
     *  强 = VIRTUAL_KEY（稍实的虚拟按键）。minSdk 26 覆盖全部三个常量。 */
    fun feedbackConstant(strength: Int): Int = when (strength.coerceIn(0, 2)) {
        0 -> HapticFeedbackConstants.CLOCK_TICK
        1 -> HapticFeedbackConstants.KEYBOARD_TAP
        else -> HapticFeedbackConstants.VIRTUAL_KEY
    }
}
