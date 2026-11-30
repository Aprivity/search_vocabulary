package com.aprivity.quickdict.overlay

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
import com.aprivity.quickdict.overlay.CardShortcutRouter.Command

class CardShortcutRouterTest {
    private val router = CardShortcutRouter()

    private fun key(
        code: Int, action: Int = KeyEvent.ACTION_DOWN, time: Long = 100,
        ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false,
        meta: Boolean = false, expanded: Boolean = true, search: Boolean = true,
        repeat: Int = 0, canceled: Boolean = false
    ) = router.route(expanded, code, action, 1, time, repeat,
        canceled, ctrl, alt, shift, meta, search)

    @Test fun collapsedNeverConsumesPlayerKeys() {
        for (code in listOf(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_S)) {
            assertFalse(key(code, expanded = false, ctrl = true).consumed)
        }
    }

    @Test fun escapeAndHardwareBackCloseAfterRelease() {
        for (code in listOf(KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK)) {
            assertEquals(CardShortcutRouter.Decision(true), key(code))
            assertEquals(Command.CLOSE, key(code, KeyEvent.ACTION_UP).command)
        }
    }

    @Test fun ctrlSTogglesOnlyOnceAcrossRoutesAndRepeats() {
        assertEquals(Command.TOGGLE_FAVORITE, key(KeyEvent.KEYCODE_S, ctrl = true).command)
        assertEquals(CardShortcutRouter.Decision(true), key(KeyEvent.KEYCODE_S, ctrl = true))
        assertEquals(CardShortcutRouter.Decision(true), key(KeyEvent.KEYCODE_S, repeat = 1))
        // Releasing Ctrl before S must not leave an unmatched key-up.
        assertEquals(CardShortcutRouter.Decision(true), key(KeyEvent.KEYCODE_S, KeyEvent.ACTION_UP))
        assertEquals(Command.TOGGLE_FAVORITE, key(KeyEvent.KEYCODE_S, time = 200, ctrl = true).command)
    }

    @Test fun plainTypingAndUnrelatedChordsAreUnchanged() {
        assertFalse(key(KeyEvent.KEYCODE_S).consumed)
        assertFalse(key(KeyEvent.KEYCODE_S, ctrl = true, shift = true).consumed)
        assertFalse(key(KeyEvent.KEYCODE_S, ctrl = true, alt = true).consumed)
        assertFalse(key(KeyEvent.KEYCODE_S, ctrl = true, meta = true).consumed)
        assertFalse(key(KeyEvent.KEYCODE_SPACE).consumed)
    }

    @Test fun favoritesPanelOnlyHandlesClose() {
        assertFalse(key(KeyEvent.KEYCODE_S, ctrl = true, search = false).consumed)
        assertTrue(key(KeyEvent.KEYCODE_ESCAPE, search = false).consumed)
        assertEquals(Command.CLOSE, key(KeyEvent.KEYCODE_ESCAPE, KeyEvent.ACTION_UP, search = false).command)
    }

    @Test fun cancellationAndCollapseResetPressedState() {
        key(KeyEvent.KEYCODE_ESCAPE)
        assertEquals(CardShortcutRouter.Decision(true),
            key(KeyEvent.KEYCODE_ESCAPE, KeyEvent.ACTION_UP, canceled = true))
        key(KeyEvent.KEYCODE_S, ctrl = true)
        router.reset()
        assertFalse(key(KeyEvent.KEYCODE_S, KeyEvent.ACTION_UP).consumed)
        assertFalse(key(KeyEvent.KEYCODE_S, expanded = false).consumed)
    }
}
