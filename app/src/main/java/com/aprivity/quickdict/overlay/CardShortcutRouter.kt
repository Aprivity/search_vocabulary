package com.aprivity.quickdict.overlay

import android.view.KeyEvent

/** Local, expanded-window shortcuts only. The accessibility service never handles these keys. */
internal class CardShortcutRouter {
    enum class Command { CLOSE, TOGGLE_FAVORITE }
    data class Decision(val consumed: Boolean, val command: Command? = null)

    private data class Press(val downTime: Long, val command: Command)
    private val pressed = mutableMapOf<Pair<Int, Int>, Press>()

    fun reset() = pressed.clear()

    fun route(
        expanded: Boolean,
        keyCode: Int,
        action: Int,
        deviceId: Int,
        downTime: Long,
        repeatCount: Int,
        canceled: Boolean,
        ctrl: Boolean,
        alt: Boolean,
        shift: Boolean,
        meta: Boolean,
        searchPanel: Boolean
    ): Decision {
        if (!expanded) {
            reset()
            return Decision(false)
        }
        val id = deviceId to keyCode
        if (action == KeyEvent.ACTION_UP) {
            val press = pressed[id] ?: return Decision(false)
            if (press.downTime != downTime) return Decision(false)
            pressed.remove(id)
            // Finish the full Esc/Back press before giving the player its focus back.
            return Decision(true, press.command.takeIf { it == Command.CLOSE && !canceled })
        }
        if (action != KeyEvent.ACTION_DOWN) return Decision(false)
        if (pressed[id]?.downTime == downTime) return Decision(true)
        pressed.remove(id)
        val command = when {
            keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BACK -> Command.CLOSE
            searchPanel && keyCode == KeyEvent.KEYCODE_S && ctrl && !alt && !shift && !meta ->
                Command.TOGGLE_FAVORITE
            else -> return Decision(false)
        }
        pressed[id] = Press(downTime, command)
        return Decision(true, command.takeIf { it == Command.TOGGLE_FAVORITE && repeatCount == 0 && !canceled })
    }
}
