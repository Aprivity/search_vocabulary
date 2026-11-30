package com.aprivity.quickdict.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.aprivity.quickdict.overlay.OverlayService

/** No window-content access, logging, persistence, or handling of unrelated keys. */
class ShortcutService : AccessibilityService() {
    private var spaceConsumed = false

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_SPACE) return false
        if (event.action == KeyEvent.ACTION_UP) {
            val consumed = spaceConsumed
            spaceConsumed = false
            return consumed
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.repeatCount > 0) return spaceConsumed
        spaceConsumed = event.isAltPressed && !event.isCtrlPressed &&
            !event.isShiftPressed && !event.isMetaPressed && OverlayService.requestToggle()
        return spaceConsumed
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { spaceConsumed = false }
}
