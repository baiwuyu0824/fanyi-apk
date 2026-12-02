package com.pcxx.realtimesubtitle

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Vosk 离线语音识别引擎。
 * 直接接受 16kHz / 16bit / mono PCM 帧（与 PlaybackAudioCapturer 输出一致），
 * 通过 partialResult 轮询输出中间结果，通过 acceptWaveForm 返回值捕获定稿句。
 * 完全离线、零密钥、零费用、音频不出本机。
 */
class VoskAsr(
    private val context: Context,
    private val lang: String,
    private val onText: (text: String, isFinal: Boolean) -> Unit,
    private val onState: (state: String) -> Unit,
    private val onError: (msg: String) -> Unit
) {
    companion object {
        private const val TAG = "VoskAsr"
        const val STATE_LOADING = "加载离线模型中…"
        const val STATE_LISTENING = "识别中…（离线）"
        const val STATE_STOPPED = "已停止"
    }

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var scope: CoroutineScope? = null
    private var partialJob: Job? = null

    // Vosk Recognizer 非线程安全：捕获线程送音频，协程读 partial，统一用锁保护
    private val lock = Any()
    @Volatile private var running = false
    private var lastPartial = ""

    val isConnected: Boolean get() = running && recognizer != null

    fun start() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope?.launch {
            onState(STATE_LOADING)
            try {
                val dir = ModelManager.ensureModel(context, lang) { msg -> onState(msg) }
                val loadedModel = Model(dir.absolutePath)
                val rec = Recognizer(loadedModel, 16000f)
                synchronized(lock) {
                    model = loadedModel
                    recognizer = rec
                    running = true
                }
                onState(STATE_LISTENING)
                startPartialPolling()
            } catch (e: Exception) {
                Log.e(TAG, "模型加载失败", e)
                onError("离线识别模型加载失败：${e.message}")
                onState(STATE_STOPPED)
            }
        }
    }

    private fun startPartialPolling() {
        partialJob = scope?.launch {
            while (running && isActive) {
                try {
                    val partial = synchronized(lock) {
                        val json = recognizer?.partialResult ?: return@synchronized ""
                        if (json.isBlank()) "" else JSONObject(json).optString("partial", "")
                    }
                    if (partial.isNotBlank() && partial != lastPartial) {
                        lastPartial = partial
                        withContext(Dispatchers.Main) { onText(partial, false) }
                    }
                } catch (_: Exception) {
                }
                delay(150)
            }
        }
    }

    /** 送入一帧 PCM；检测到完整语句时通过 onText(final=true) 回调 */
    fun sendPcm(frame: ByteArray) {
        if (!running) return
        try {
            val finalText = synchronized(lock) {
                val rec = recognizer ?: return@synchronized null
                if (rec.acceptWaveForm(frame, frame.size)) {
                    val json = rec.result
                    if (json.isBlank()) null
                    else JSONObject(json).optString("text", "").trim().ifBlank { null }
                } else {
                    null
                }
            }
            if (!finalText.isNullOrBlank()) {
                lastPartial = ""
                onText(finalText, true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "识别音频帧失败: ${e.message}")
        }
    }

    fun finish() {
        running = false
        partialJob?.cancel()
        try {
            synchronized(lock) {
                recognizer?.let { rec ->
                    try {
                        val json = rec.finalResult
                        if (!json.isNullOrBlank()) {
                            val text = JSONObject(json).optString("text", "").trim()
                            if (text.isNotBlank()) onText(text, true)
                        }
                    } finally {
                        rec.close()
                    }
                }
                recognizer = null
                model?.close()
                model = null
            }
        } catch (e: Exception) {
            Log.w(TAG, "关闭识别器失败: ${e.message}")
        }
        scope?.cancel()
        scope = null
        onState(STATE_STOPPED)
    }
}
