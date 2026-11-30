package com.aprivity.quickdict.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.view.Display
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.aprivity.quickdict.MainActivity
import com.aprivity.quickdict.R
import com.aprivity.quickdict.data.DictionaryRepository
import com.aprivity.quickdict.data.VocabularyStore
import com.aprivity.quickdict.speech.OfflineSpeaker
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class OverlayService : Service() {
    companion object {
        private const val CHANNEL = "quickdict_overlay"
        private const val NOTIFICATION = 1
        private const val ACTION_STOP = "com.aprivity.quickdict.STOP"
        private val COMMON_FLAGS = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        internal val COLLAPSED_FLAGS = COMMON_FLAGS or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        internal val EXPANDED_FLAGS = COMMON_FLAGS or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        @Volatile private var active: OverlayService? = null
        val isRunning: Boolean get() = active != null

        /** Accessibility shortcut only works after the user explicitly starts the service. */
        fun requestToggle(): Boolean {
            val service = active ?: return false
            service.root.post {
                if (active === service) {
                    if (service.expanded) service.collapse() else service.expand()
                }
            }
            return true
        }
    }

    private lateinit var windowContext: Context
    private lateinit var manager: WindowManager
    private lateinit var root: OverlayRoot
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var bubble: TextView
    private lateinit var card: OverlayCard
    private lateinit var dictionary: DictionaryRepository
    private lateinit var vocabulary: VocabularyStore
    private lateinit var speaker: OfflineSpeaker
    private val worker = Executors.newSingleThreadExecutor()
    private var attached = false
    private var expanded = false
    private var right = true
    private var anchorFraction = .5f
    private val preferences by lazy { getSharedPreferences("overlay_position", MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val notification = notification()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION, notification)
            }
            if (!attached) createOverlay()
        } catch (error: Exception) {
            Toast.makeText(this, "无法显示悬浮窗：${error.message}", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun notification(): Notification {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "QuickDict 悬浮窗",
            NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_quickdict)
            .setContentTitle("QuickDict 正在运行")
            .setContentText("点击圆形按钮或 Alt + Space 展开 / 收起")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "停止", stop).build())
            .build()
    }

    private fun createOverlay() {
        val display = checkNotNull(getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        windowContext = createDisplayContext(display).createWindowContext(
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        manager = windowContext.getSystemService(WindowManager::class.java)
        dictionary = DictionaryRepository(applicationContext)
        vocabulary = VocabularyStore(applicationContext)
        speaker = OfflineSpeaker(applicationContext)

        right = preferences.getBoolean("right", true)
        anchorFraction = preferences.getFloat("y", .5f).coerceIn(0f, 1f)
        root = OverlayRoot(windowContext).apply {
            isFocusableInTouchMode = true
            descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
            onOutside = { if (expanded) collapse() }
            onWindowFocused = { if (expanded) card.windowFocused() }
            onShortcut = { if (expanded) card.handleShortcutKey(it) else false }
            onKey = { if (expanded) card.handleKey(it) else false }
        }
        bubble = TextView(windowContext).apply {
            text = "Q"; textSize = 17f; gravity = Gravity.CENTER
            setTextColor(mainText)
            background = windowContext.rounded(0xC9273746.toInt(), 20)
            contentDescription = "展开 QuickDict 查词"
            isClickable = true
            setOnClickListener { expand() }
        }
        card = OverlayCard(windowContext, dictionary, vocabulary, speaker, worker, ::collapse)
        root.addView(bubble, FrameLayout.LayoutParams(-1, -1))
        configureDragging()
        val size = windowContext.dp(40)
        params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            COLLAPSED_FLAGS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            setFitInsetsTypes(0)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            title = "QuickDict"
        }
        position(size, size)
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (attached && expanded) {
                // As candidates/results change height, keep the card entirely on-screen.
                root.post { if (attached && expanded) repositionCard() }
            }
        }
        manager.addView(root, params)
        attached = true
        active = this
        worker.execute {
            // Copy the bundled database before the first lookup, without blocking the UI.
            runCatching { dictionary.warmUp() }
        }
    }

    private fun bounds(): Rect {
        val metrics = manager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        return Rect(metrics.bounds.left + insets.left, metrics.bounds.top + insets.top,
            metrics.bounds.right - insets.right, metrics.bounds.bottom - insets.bottom)
    }

    private fun position(width: Int, height: Int) {
        val rect = bounds()
        val size = windowContext.dp(40)
        val anchorY = rect.top + ((rect.height() - size).coerceAtLeast(0) * anchorFraction).roundToInt()
        params.x = if (right) (rect.right - width).coerceAtLeast(rect.left) else rect.left
        params.y = anchorY.coerceIn(rect.top, (rect.bottom - height).coerceAtLeast(rect.top))
    }

    private fun configureDragging() {
        val slop = ViewConfiguration.get(windowContext).scaledTouchSlop
        var startX = 0f
        var startY = 0f
        var originalX = 0
        var originalY = 0
        var dragged = false
        bubble.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX; startY = event.rawY
                    originalX = params.x; originalY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX; val dy = event.rawY - startY
                    if (abs(dx) > slop || abs(dy) > slop) dragged = true
                    if (dragged) {
                        val rect = bounds()
                        val size = windowContext.dp(40)
                        params.x = (originalX + dx).roundToInt().coerceIn(rect.left, (rect.right - size).coerceAtLeast(rect.left))
                        params.y = (originalY + dy).roundToInt().coerceIn(rect.top, (rect.bottom - size).coerceAtLeast(rect.top))
                        updateWindow()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragged) {
                        snap()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        view.performClick()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snap() {
        val rect = bounds()
        val size = windowContext.dp(40)
        right = params.x + size / 2 >= rect.centerX()
        anchorFraction = ((params.y - rect.top).toFloat() /
            (rect.height() - size).coerceAtLeast(1)).coerceIn(0f, 1f)
        preferences.edit().putBoolean("right", right).putFloat("y", anchorFraction).apply()
        position(size, size)
        updateWindow()
    }

    private fun expand() {
        if (!attached) return
        if (expanded) {
            card.reveal()
            return
        }
        expanded = true
        root.removeAllViews()
        root.addView(card, FrameLayout.LayoutParams(-1, -2))
        params.width = windowContext.dp(320).coerceAtMost(bounds().width().coerceAtLeast(1))
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        // Crucial: this is the only state that omits FLAG_NOT_FOCUSABLE.
        params.flags = EXPANDED_FLAGS
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        card.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(bounds().height().coerceAtLeast(1), View.MeasureSpec.AT_MOST))
        position(params.width, card.measuredHeight)
        updateWindow()
        card.reveal()
    }

    private fun repositionCard() {
        val beforeX = params.x
        val beforeY = params.y
        position(params.width, root.height.coerceAtLeast(windowContext.dp(40)))
        if (beforeX != params.x || beforeY != params.y) updateWindow()
    }

    private fun collapse() {
        if (!attached || !expanded) return
        card.hide()
        expanded = false
        root.removeAllViews()
        root.addView(bubble, FrameLayout.LayoutParams(-1, -1))
        val size = windowContext.dp(40)
        params.width = size; params.height = size
        // Restore pass-through keyboard focus BEFORE returning to the player.
        params.flags = COLLAPSED_FLAGS
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        position(size, size)
        updateWindow()
    }

    private fun updateWindow() {
        if (!attached) return
        try {
            manager.updateViewLayout(root, params)
        } catch (error: Exception) {
            stopSelf()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!attached) return
        val size = windowContext.dp(40)
        if (expanded) {
            params.width = windowContext.dp(320).coerceAtMost(bounds().width().coerceAtLeast(1))
            position(params.width, root.height.coerceAtLeast(size))
        } else {
            params.width = size; params.height = size
            position(size, size)
        }
        updateWindow()
    }

    override fun onDestroy() {
        if (active === this) active = null
        if (::card.isInitialized) card.dispose()
        if (attached) {
            attached = false
            runCatching { manager.removeViewImmediate(root) }
        }
        if (::speaker.isInitialized) speaker.close()
        worker.execute {
            if (::dictionary.isInitialized) dictionary.close()
            if (::vocabulary.isInitialized) vocabulary.close()
        }
        worker.shutdown()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
