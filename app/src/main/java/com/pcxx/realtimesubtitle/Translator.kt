package com.pcxx.realtimesubtitle

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 翻译模块：调用 DeepSeek Chat Completions API（OpenAI 兼容格式）。
 *
 * DeepSeek 的 deepseek-flash 模型支持自动识别源语言并翻译到目标语言。
 * 关键点：V4 系列默认开启 thinking（思考模式），翻译场景必须显式关闭，
 * 否则延迟高、token 消耗大。
 */
class Translator(
    private val apiKey: String,
    private val targetLang: String
) {
    companion object {
        private const val TAG = "Translator"
        private const val URL = "https://api.deepseek.com/chat/completions"
        private const val MODEL = "deepseek-flash"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun translate(text: String): String = withContext(Dispatchers.IO) {
        if (targetLang.isBlank() || text.isBlank()) return@withContext text
        if (apiKey.isBlank()) {
            Log.w(TAG, "DeepSeek API Key 未配置")
            return@withContext text
        }

        val targetName = when (targetLang) {
            "zh" -> "简体中文"
            "en" -> "英语"
            "ja" -> "日语"
            else -> targetLang
        }

        try {
            val payload = JSONObject()
                .put("model", MODEL)
                .put("thinking", JSONObject().put("type", "disabled"))  // 关闭思考，降低延迟
                .put("temperature", 0)
                .put("max_tokens", 512)
                .put("messages", JSONArray()
                    .put(JSONObject()
                        .put("role", "system")
                        .put("content", "你是字幕翻译器。把用户给出的文本准确翻译成$targetName。" +
                                "只输出译文本身，不要解释、不要加引号、不要添加任何前缀。"))
                    .put(JSONObject()
                        .put("role", "user")
                        .put("content", text))
                )
                .toString()

            val request = Request.Builder()
                .url(URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json; charset=utf-8")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()

            client.newCall(request).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    Log.w(TAG, "DeepSeek HTTP ${resp.code}: ${respBody.take(300)}")
                    return@withContext text
                }
                val root = JSONObject(respBody)
                val content = root.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    .orEmpty()
                    .trim()

                if (content.isBlank()) {
                    Log.w(TAG, "DeepSeek 返回空译文: ${respBody.take(300)}")
                    text
                } else {
                    content
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "翻译失败: ${e.message}")
            text
        }
    }
}
