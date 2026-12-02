package com.pcxx.realtimesubtitle

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import com.pcxx.realtimesubtitle.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var config: AppConfig
    private var mediaProjectionDenied = false

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val recordAudioOk = results[Manifest.permission.RECORD_AUDIO] == true
            if (!recordAudioOk) {
                toast("需要 RECORD_AUDIO 权限才能捕获系统播放的音频")
            }
        }

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                ContextCompat.startForegroundService(
                    this, SubtitleService.startIntent(this, result.resultCode, result.data!!)
                )
            } else {
                mediaProjectionDenied = true
                toast("已取消录屏授权，无法捕获其他 App 的声音")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        config = AppConfig(this)

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnStartStop.setOnClickListener {
            if (isServiceRunning()) stopService() else startCaptureFlow()
        }

        observeBus()
        refreshConfigHint()
    }

    override fun onResume() {
        super.onResume()
        refreshConfigHint()
        updateButtons(isServiceRunning())
    }

    private fun observeBus() {
        SubtitleBus.subtitle.observe(this, Observer { sub ->
            binding.textOriginal.text = sub.original
            binding.textTranslated.text = sub.translated
            binding.textMeta.text = if (sub.isFinal) "完整句" else "识别中…"
        })
        SubtitleBus.status.observe(this, Observer { status ->
            binding.textStatus.text = status
        })
        SubtitleBus.error.observe(this, Observer { msg ->
            if (msg.isNotBlank()) {
                toast(msg)
                SubtitleBus.setError("")
            }
        })
    }

    private fun startCaptureFlow() {
        if (!config.isConfigured) {
            toast("已开启翻译，请先在设置中填写 DeepSeek API Key；或选「关闭翻译」零密钥使用")
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }

        // 1. RECORD_AUDIO（及通知权限）
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) {
            requestPermissionLauncher.launch(needed.toTypedArray())
            toast("请先授予麦克风与通知权限，然后再次点击开始")
            return
        }

        // 2. 悬浮窗权限（可选）
        if (config.overlayEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            && !Settings.canDrawOverlays(this)) {
            toast("请为「实时字幕」开启悬浮窗权限，然后再次点击开始")
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ))
            return
        }

        // 3. MediaProjection 授权（系统录屏确认框）——必须每次会话由用户确认
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun stopService() {
        startService(SubtitleService.stopIntent(this))
        updateButtons(false)
    }

    private fun isServiceRunning(): Boolean {
        val manager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        for (info in manager.getRunningServices(Int.MAX_VALUE)) {
            if (info.service.className == SubtitleService::class.java.name) return true
        }
        return false
    }

    private fun updateButtons(running: Boolean) {
        binding.btnStartStop.text = if (running) {
            getString(R.string.btn_stop)
        } else {
            getString(R.string.btn_start)
        }
        binding.btnStartStop.isEnabled = true
    }

    private fun refreshConfigHint() {
        binding.textConfigHint.visibility = if (config.isConfigured) View.GONE else View.VISIBLE
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
