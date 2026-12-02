package com.pcxx.realtimesubtitle

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * 悬浮字幕窗：在其他 App（如视频播放器）之上显示字幕。
 * 需要 SYSTEM_ALERT_WINDOW 权限。
 */
class SubtitleOverlay(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var textView: TextView? = null
    private var added = false

    val canDrawOverlay: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun show() {
        if (added || !canDrawOverlay) return
        val tv = TextView(context).apply {
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#99000000"))
            setPadding(28, 20, 28, 20)
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 120
        }
        try {
            windowManager.addView(tv, params)
            textView = tv
            added = true
        } catch (e: Exception) {
            Log.w("SubtitleOverlay", "添加悬浮窗失败: ${e.message}")
        }
    }

    fun update(text: String) {
        textView?.post {
            if (text.isNotBlank()) {
                textView?.text = text
            }
        }
    }

    fun hide() {
        if (added) {
            try {
                textView?.let { windowManager.removeView(it) }
            } catch (_: Exception) {
            }
            textView = null
            added = false
        }
    }
}
