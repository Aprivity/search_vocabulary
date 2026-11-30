package com.aprivity.quickdict.overlay

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout

/** Window root receives ACTION_OUTSIDE even when a child input owns keyboard focus. */
class OverlayRoot(context: Context) : FrameLayout(context) {
    var onOutside: (() -> Unit)? = null
    var onShortcut: ((KeyEvent) -> Boolean)? = null
    var onKey: ((KeyEvent) -> Boolean)? = null
    var onWindowFocused: (() -> Unit)? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutside?.invoke()
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    // Ctrl combinations can be delivered as keyboard shortcuts, and an IME may
    // otherwise consume Esc/Back before ordinary dispatchKeyEvent reaches us.
    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean =
        onShortcut?.invoke(event) == true || super.dispatchKeyEventPreIme(event)

    override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean =
        onShortcut?.invoke(event) == true || super.dispatchKeyShortcutEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        onShortcut?.invoke(event) == true || onKey?.invoke(event) == true || super.dispatchKeyEvent(event)

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) onWindowFocused?.invoke()
    }
}
