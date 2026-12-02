package com.pcxx.realtimesubtitle

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 前台服务：持有 MediaProjection 令牌，编排「音频捕获 → ASR 识别 → 翻译 → 字幕广播」。
 * 采用前台服务是为了在切到其他 App（如视频播放器）时仍持续采集与识别。
 */
class SubtitleService : Service() {

    companion object {
        private const val TAG = "SubtitleService"
        private const val CHANNEL_ID = "subtitle_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        fun startIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, SubtitleService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }

        fun stopIntent(context: Context): Intent =
            Intent(context, SubtitleService::class.java).apply { action = ACTION_STOP }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var config: AppConfig
    private var projection: MediaProjection? = null
    private var capturer: PlaybackAudioCapturer? = null
    private var asr: VoskAsr? = null
    private var translator: Translator? = null
    private var overlay: SubtitleOverlay? = null

    // 中间结果缓存：同一句的中间态连续推送，翻译只在稳态(final)时进行，降低 API 开销
    private var lastFinalText = ""

    override fun onCreate() {
        super.onCreate()
        config = AppConfig(this)
        createChannel()
        val notification = buildNotification("准备中…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+：mediaProjection 类型前台服务必须显式声明 service type
            startForeground(
                NOTIFICATION_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode == -1 || data == null) {
                    SubtitleBus.setError("MediaProjection 授权数据无效，请重试")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startCapturing(resultCode, data)
            }
            ACTION_STOP -> stopCapturing()
        }
        return START_NOT_STICKY
    }

    private fun startCapturing(resultCode: Int, data: Intent) {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)

            // Android 14+：注册令牌失效回调，授权被撤销时立即停止
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                projection?.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.w(TAG, "MediaProjection 令牌被撤销")
                        SubtitleBus.setError("录屏授权已结束，字幕停止")
                        stopCapturing()
                    }
                }, null)
            }

            translator = if (config.needsTranslationKey) {
                Translator(config.deepseekApiKey, config.translateTo)
            } else null

            overlay = SubtitleOverlay(applicationContext).apply {
                if (config.overlayEnabled) show()
            }

            asr = VoskAsr(
                context = applicationContext,
                lang = config.asrLang,
                onText = { text, isFinal -> handleRecognized(text, isFinal) },
                onState = { state ->
                    SubtitleBus.setStatus(state)
                    updateNotification(state)
                },
                onError = { msg -> SubtitleBus.setError(msg) }
            ).also { it.start() }

            capturer = PlaybackAudioCapturer(
                projection = projection!!,
                onPcmFrame = { frame -> asr?.sendPcm(frame) },
                onError = { msg -> SubtitleBus.setError(msg) }
            ).also { it.start() }

            SubtitleBus.setStatus(VoskAsr.STATE_LISTENING)
        } catch (e: SecurityException) {
            SubtitleBus.setError("启动失败：${e.message}")
            stopCapturing()
        } catch (e: Exception) {
            SubtitleBus.setError("启动异常：${e.message}")
            stopCapturing()
        }
    }

    private fun handleRecognized(text: String, isFinal: Boolean) {
        val isNewFinal = isFinal && text != lastFinalText

        // 稳态且开启翻译：先显示原文，再异步补上译文
        if (isNewFinal && config.translateTo.isNotBlank()) {
            lastFinalText = text
            SubtitleBus.push(text, text, true)
            overlay?.update(text)
            scope.launch {
                val translated = translator?.translate(text) ?: text
                SubtitleBus.push(text, translated, true)
                overlay?.update(translated)
            }
        } else {
            if (isFinal) lastFinalText = text
            SubtitleBus.push(text, text, isFinal)
            overlay?.update(text)
        }
    }

    private fun stopCapturing() {
        capturer?.stop()
        capturer = null
        asr?.finish()
        asr = null
        overlay?.hide()
        overlay = null
        try {
            projection?.stop()
        } catch (_: Exception) {
        }
        projection = null
        SubtitleBus.setStatus(VoskAsr.STATE_STOPPED)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "实时字幕", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "系统音频字幕采集服务" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val intent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("实时字幕运行中")
            .setContentText(status)
            .setContentIntent(intent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(status: String) {
        try {
            NotificationManagerCompat.from(this)
                .notify(NOTIFICATION_ID, buildNotification(status))
        } catch (_: SecurityException) {
            // Android 13+ 未授予通知权限时忽略
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
