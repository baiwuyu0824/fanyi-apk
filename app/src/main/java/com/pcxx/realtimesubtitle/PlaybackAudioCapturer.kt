package com.pcxx.realtimesubtitle

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 系统播放音频捕获器。
 *
 * 基于 Android 10 (API 29) 的 AudioPlaybackCapture：
 * - 能捕获其他 App 播放的、usage 为 USAGE_MEDIA / USAGE_GAME / USAGE_UNKNOWN 的音频；
 * - 播放方若设置 android:allowAudioPlaybackCapture="false" 则无法捕获（如部分版权/通信类 App）；
 * - 需要 MediaProjection 授权令牌 + RECORD_AUDIO 权限。
 *
 * 输出：16kHz / 单声道 / 16bit PCM，每 200ms 一帧回调（6400 字节）。
 */
class PlaybackAudioCapturer(
    private val projection: MediaProjection,
    private val onPcmFrame: (ByteArray) -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        private const val TAG = "PlaybackAudioCapturer"
        const val SAMPLE_RATE = 16000
        const val FRAME_BYTES = 6400          // 200ms * 16000 * 2bytes
    }

    private val running = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null

    val isRunning: Boolean get() = running.get()

    fun start() {
        if (running.get()) return
        try {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minBuffer, FRAME_BYTES * 4)

            val record = AudioRecord.Builder()
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(bufferSize)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                onError("音频捕获初始化失败：设备不支持或其他应用占用，请检查 RECORD_AUDIO 权限")
                record.release()
                return
            }

            audioRecord = record
            record.startRecording()
            running.set(true)

            captureThread = Thread({
                val buffer = ByteArray(FRAME_BYTES)
                while (running.get()) {
                    var offset = 0
                    // 凑满一帧 6400 字节再发送，保证 1:1 实时率
                    while (offset < FRAME_BYTES && running.get()) {
                        val read = record.read(buffer, offset, FRAME_BYTES - offset)
                        if (read > 0) {
                            offset += read
                        } else if (read == AudioRecord.ERROR_INVALID_OPERATION ||
                                   read == AudioRecord.ERROR_BAD_VALUE) {
                            Log.e(TAG, "AudioRecord.read 错误: $read")
                            onError("音频读取失败($read)，可能是授权被撤销")
                            running.set(false)
                            break
                        } else {
                            Thread.sleep(10)
                        }
                    }
                    if (running.get() && offset == FRAME_BYTES) {
                        onPcmFrame(buffer.copyOf())
                    }
                }
            }, "audio-capture-thread").apply { isDaemon = true; start() }

            Log.i(TAG, "音频捕获已启动, sampleRate=$SAMPLE_RATE, bufferSize=$bufferSize")
        } catch (e: SecurityException) {
            onError("音频捕获被系统拒绝：${e.message}")
        } catch (e: Exception) {
            onError("音频捕获启动异常：${e.message}")
        }
    }

    fun stop() {
        running.set(false)
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        audioRecord?.release()
        audioRecord = null
        captureThread = null
        Log.i(TAG, "音频捕获已停止")
    }
}
