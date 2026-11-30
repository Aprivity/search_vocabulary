package com.aprivity.quickdict.overlay

import android.view.WindowManager.LayoutParams
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowFlagsTest {
    @Test fun collapsedWindowDoesNotOwnKeyboard() {
        val flags = OverlayService.COLLAPSED_FLAGS
        assertEquals(LayoutParams.FLAG_NOT_FOCUSABLE, flags and LayoutParams.FLAG_NOT_FOCUSABLE)
        assertEquals(LayoutParams.FLAG_NOT_TOUCH_MODAL, flags and LayoutParams.FLAG_NOT_TOUCH_MODAL)
        assertEquals(0, flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
    }

    @Test fun expandedWindowAcceptsKeyboardAndDetectsOutsideTouch() {
        val flags = OverlayService.EXPANDED_FLAGS
        assertEquals(0, flags and LayoutParams.FLAG_NOT_FOCUSABLE)
        assertEquals(LayoutParams.FLAG_NOT_TOUCH_MODAL, flags and LayoutParams.FLAG_NOT_TOUCH_MODAL)
        assertEquals(LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, flags and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
    }
}
