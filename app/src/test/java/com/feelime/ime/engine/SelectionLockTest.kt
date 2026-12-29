package com.feelime.ime.engine

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionLockTest {
    @Test
    fun selectionRequiresKnownNonCollapsedRange() {
        assertFalse(SelectionLock.hasSelection(-1, -1))
        assertFalse(SelectionLock.hasSelection(-1, 3))
        assertFalse(SelectionLock.hasSelection(2, 2))
        assertTrue(SelectionLock.hasSelection(0, 3))
        assertTrue(SelectionLock.hasSelection(4, 1))
    }

    @Test
    fun lockedOnlyForHostSelectionOutsidePanelInput() {
        assertTrue(SelectionLock.isLocked(0, 5, panelInputActive = false))
        assertFalse(SelectionLock.isLocked(0, 5, panelInputActive = true))
        assertFalse(SelectionLock.isLocked(3, 3, panelInputActive = false))
        assertFalse(SelectionLock.isLocked(-1, 5, panelInputActive = false))
    }

    @Test
    fun editingAndEditingCombosAreBlocked() {
        listOf(
            KeyEvent.KEYCODE_A,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_TAB,
        ).forEach { code ->
            assertFalse("code=$code", SelectionLock.allowsKey(code, ctrl = false, altOrMeta = false))
        }
        assertFalse(SelectionLock.allowsKey(KeyEvent.KEYCODE_V, ctrl = true, altOrMeta = false))
        assertFalse(SelectionLock.allowsKey(KeyEvent.KEYCODE_X, ctrl = true, altOrMeta = false))
        assertFalse(SelectionLock.allowsKey(KeyEvent.KEYCODE_Z, ctrl = true, altOrMeta = false))
        assertFalse(SelectionLock.allowsKey(KeyEvent.KEYCODE_C, ctrl = false, altOrMeta = false))
        assertFalse(SelectionLock.allowsKey(KeyEvent.KEYCODE_C, ctrl = true, altOrMeta = true))
    }

    @Test
    fun navigationAndReadOnlyCombosPassThrough() {
        listOf(
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_ESCAPE,
        ).forEach { code ->
            assertTrue("code=$code", SelectionLock.allowsKey(code, ctrl = false, altOrMeta = false))
        }
        assertTrue(SelectionLock.allowsKey(KeyEvent.KEYCODE_C, ctrl = true, altOrMeta = false))
        assertTrue(SelectionLock.allowsKey(KeyEvent.KEYCODE_A, ctrl = true, altOrMeta = false))
    }
}
