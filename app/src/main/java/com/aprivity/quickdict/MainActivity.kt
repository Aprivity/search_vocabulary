package com.aprivity.quickdict

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.aprivity.quickdict.accessibility.ShortcutService
import com.aprivity.quickdict.overlay.OverlayService

class MainActivity : Activity() {
    private lateinit var overlayButton: Button
    private lateinit var notificationButton: Button
    private lateinit var shortcutButton: Button
    private lateinit var serviceButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(36), dp(24), dp(32))
        }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, LinearLayout.LayoutParams(dp(400).coerceAtMost(
            (resources.displayMetrics.widthPixels - dp(48)).coerceAtLeast(dp(160))), ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(TextView(this).apply {
            text = "QuickDict"; textSize = 32f; setTextColor(Color.WHITE)
        })
        column.addView(TextView(this).apply {
            text = "离线听力查词 · 不离开播放器\n授权后启动悬浮窗，Alt + Space 可快捷展开及收起。"
            textSize = 15f; setTextColor(0xFFB0BEC5.toInt())
            setPadding(0, dp(10), 0, dp(20))
        })
        fun button(action: () -> Unit): Button = Button(this).apply {
            isAllCaps = false
            setOnClickListener { action() }
            column.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        overlayButton = button {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
        }
        notificationButton = button {
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
                } else {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                }
            } else {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        shortcutButton = button { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        serviceButton = button {
            if (OverlayService.isRunning) {
                stopService(Intent(this, OverlayService::class.java))
            } else if (Settings.canDrawOverlays(this)) {
                try {
                    startForegroundService(Intent(this, OverlayService::class.java))
                } catch (error: Exception) {
                    Toast.makeText(this, "启动失败：${error.message}", Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(this, "请先允许在其他应用上层显示", Toast.LENGTH_SHORT).show()
            }
            serviceButton.postDelayed({ refresh() }, 300)
        }
        column.addView(TextView(this).apply {
            text = "展开：输入单词 · ↑↓ 选择 · Enter 查词 · Ctrl+S 收藏/取消 · Esc 或 Alt+Space 收起\n\n无障碍为可选权限，只识别 Alt + Space。发音需要系统已安装的离线英语语音。"
            setPadding(0, dp(16), 0, 0)
            textSize = 13f; setTextColor(0xFFB0BEC5.toInt())
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() { super.onResume(); refresh() }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        overlayButton.text = if (Settings.canDrawOverlays(this)) "悬浮窗权限：已允许" else "允许悬浮窗（必需）"
        val notificationEnabled = getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
        notificationButton.text = if (notificationEnabled) "通知权限：已允许" else "允许服务通知（建议）"
        val enabled = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any {
                val service = it.resolveInfo.serviceInfo
                ComponentName(service.packageName, service.name) == ComponentName(this, ShortcutService::class.java)
            }
        shortcutButton.text = if (enabled) "Alt + Space：已启用" else "启用 Alt + Space（可选）"
        serviceButton.text = if (OverlayService.isRunning) "停止悬浮窗" else "启动悬浮窗"
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
}
