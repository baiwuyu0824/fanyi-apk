package com.pcxx.realtimesubtitle

import androidx.lifecycle.MutableLiveData

/**
 * 字幕事件总线：服务层识别出的字幕通过它广播给 Activity 与悬浮窗。
 */
object SubtitleBus {
    data class Subtitle(
        val original: String,      // 识别原文
        val translated: String,    // 译文（关闭翻译时为原文）
        val isFinal: Boolean,      // 是否为稳态结果
        val seq: Int               // 自增序号，用于去重与顺序
    )

    val subtitle = MutableLiveData<Subtitle>()
    val status = MutableLiveData<String>("未开始")
    val error = MutableLiveData<String>("")

    private var seq = 0

    fun push(original: String, translated: String, isFinal: Boolean) {
        subtitle.postValue(Subtitle(original, translated, isFinal, ++seq))
    }

    fun setStatus(value: String) = status.postValue(value)

    fun setError(value: String) = error.postValue(value)
}
