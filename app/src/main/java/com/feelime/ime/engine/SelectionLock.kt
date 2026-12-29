package com.feelime.ime.engine

import android.view.KeyEvent

/**
 * 选中文字保护（移动端防误触）：编辑框存在非折叠选区时，禁止一切会改写
 * 编辑框内容的输入，避免误触键盘把选中文字替换/删除。
 *
 * 判定逻辑集中在这里，供 FeelimeService（桥门闸 / 键盘状态推送 / 硬键决策）
 * 与 InputConnectionEditorPort（编辑器写入兜底）共用；JVM 单测直接覆盖。
 */
object SelectionLock {
    /** 选区是否为「选中了文字」（非折叠且两端都已知；-1 是宿主未知坐标）。 */
    fun hasSelection(selStart: Int, selEnd: Int): Boolean =
        selStart >= 0 && selEnd >= 0 && selStart != selEnd

    /**
     * 是否应锁定输入：选中文字且不在面板内输入（面板输入改道到自家
     * WebView，不碰宿主编辑框）。
     */
    fun isLocked(selStart: Int, selEnd: Int, panelInputActive: Boolean): Boolean =
        !panelInputActive && hasSelection(selStart, selEnd)

    /**
     * 选中态下放行的控制层/物理键盘按键（其余一律拒绝）。
     *
     * 只放行不改写文本的光标与只读组合：方向键（可折叠选区，或 Shift+方向
     * 扩选）、Home/End/Page、ESC、Ctrl+C 复制、Ctrl+A 全选（只改选区）。
     * 字符、DEL/退格、回车、空格、Tab、Ctrl+V 粘贴、Ctrl+X 剪切、Ctrl+Z
     * 撤销等全部拦截。
     */
    fun allowsKey(keyCode: Int, ctrl: Boolean, altOrMeta: Boolean): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_ESCAPE,
            -> return true
        }
        return ctrl && !altOrMeta &&
            (keyCode == KeyEvent.KEYCODE_C || keyCode == KeyEvent.KEYCODE_A)
    }
}
