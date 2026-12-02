package com.pcxx.realtimesubtitle

import android.content.Context
import android.content.SharedPreferences

/**
 * 应用配置：识别语言与翻译参数持久化。
 * 语音识别使用 Vosk 离线模型，无需任何密钥；仅翻译（可选）需要 DeepSeek Key。
 */
class AppConfig(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("rt_subtitle_cfg", Context.MODE_PRIVATE)

    /** 识别语言：cn / en / ja（Vosk 单语种模型，需预先选定） */
    var asrLang: String
        get() = sp.getString(KEY_ASR_LANG, DEFAULT_ASR_LANG) ?: DEFAULT_ASR_LANG
        set(value) = sp.edit().putString(KEY_ASR_LANG, value).apply()

    /** 翻译目标语言：zh / en / ja，空字符串表示关闭翻译 */
    var translateTo: String
        get() = sp.getString(KEY_TRANSLATE_TO, "zh") ?: "zh"
        set(value) = sp.edit().putString(KEY_TRANSLATE_TO, value).apply()

    /** 是否显示悬浮窗字幕 */
    var overlayEnabled: Boolean
        get() = sp.getBoolean(KEY_OVERLAY, false)
        set(value) = sp.edit().putBoolean(KEY_OVERLAY, value).apply()

    /** DeepSeek API Key（仅翻译需要；关闭翻译时可不填） */
    var deepseekApiKey: String
        get() = sp.getString(KEY_DEEPSEEK_KEY, "") ?: ""
        set(value) = sp.edit().putString(KEY_DEEPSEEK_KEY, value.trim()).apply()

    /** 翻译是否需要密钥：目标语言非空即需要 DeepSeek Key */
    val needsTranslationKey: Boolean
        get() = translateTo.isNotBlank()

    /** 语音识别完全离线免费，只要求翻译配置齐备（关闭翻译则恒为 true） */
    val isConfigured: Boolean
        get() = !needsTranslationKey || deepseekApiKey.isNotBlank()

    companion object {
        private const val KEY_DEEPSEEK_KEY = "deepseek_key"
        private const val KEY_ASR_LANG = "asr_lang"
        private const val KEY_TRANSLATE_TO = "translate_to"
        private const val KEY_OVERLAY = "overlay"

        const val DEFAULT_ASR_LANG = "cn"

        val ASR_LANG_ENTRIES = arrayOf(
            "中文普通话" to "cn",
            "英语" to "en",
            "日语" to "ja"
        )

        val LANG_ENTRIES = arrayOf(
            "翻译成中文" to "zh",
            "翻译成英文" to "en",
            "翻译成日语" to "ja",
            "关闭翻译（零密钥）" to ""
        )
    }
}
