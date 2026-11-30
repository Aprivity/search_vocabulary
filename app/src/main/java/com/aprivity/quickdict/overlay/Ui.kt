package com.aprivity.quickdict.overlay

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.Color
import android.view.Gravity
import android.widget.TextView

internal fun Context.dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
internal val mainText = Color.rgb(237, 241, 245)
internal val secondaryText = Color.rgb(164, 178, 191)
internal val accentText = Color.rgb(145, 204, 255)

internal fun Context.rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
    setColor(color); cornerRadius = dp(radius).toFloat()
}

internal fun Context.action(label: String, description: String, click: () -> Unit): TextView =
    TextView(this).apply {
        text = label; textSize = 18f; gravity = Gravity.CENTER
        setTextColor(mainText)
        contentDescription = description
        minWidth = dp(36); minHeight = dp(32)
        setPadding(dp(5), 0, dp(5), 0)
        background = RippleDrawable(ColorStateList.valueOf(0x338AC8FF), rounded(0x183B4B5C, 8), null)
        isClickable = true
        isFocusable = false
        setOnClickListener { click() }
    }
