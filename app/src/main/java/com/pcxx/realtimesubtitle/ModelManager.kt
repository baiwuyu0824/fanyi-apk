package com.pcxx.realtimesubtitle

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * Vosk 离线识别模型管理：检查、下载、解压。
 * 模型托管在 alphacephei.com（Vosk 官方站，Apache 2.0），仅首次使用时下载，
 * 之后识别全程离线，不上传任何音频。
 */
object ModelManager {
    private const val BASE_URL = "https://alphacephei.com/vosk/models/"

    /** 语言代码 → 官方 small 模型目录名（40–48MB，适合手机） */
    val MODEL_NAMES = mapOf(
        "cn" to "vosk-model-small-cn-0.22",
        "en" to "vosk-model-small-en-us-0.15",
        "ja" to "vosk-model-small-ja-0.22"
    )

    fun modelDir(context: Context, lang: String): File {
        val name = MODEL_NAMES[lang] ?: MODEL_NAMES["cn"]!!
        return File(context.filesDir, "models/$name")
    }

    fun isReady(context: Context, lang: String): Boolean =
        File(modelDir(context, lang), "conf/model.conf").exists()

    suspend fun ensureModel(
        context: Context,
        lang: String,
        onProgress: (String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = modelDir(context, lang)
        if (File(dir, "conf/model.conf").exists()) return@withContext dir

        val name = MODEL_NAMES[lang]
            ?: throw IllegalArgumentException("不支持的识别语言: $lang")
        val zip = File(context.cacheDir, "$name.zip")
        val url = "$BASE_URL$name.zip"

        onProgress("首次使用需下载离线模型（约 50MB）…")
        val client = OkHttpClient()
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("模型下载失败: HTTP ${response.code}")
            val body = response.body ?: throw Exception("模型下载失败: 空响应")
            val total = body.contentLength()
            BufferedInputStream(body.byteStream()).use { input ->
                FileOutputStream(zip).use { output ->
                    val buf = ByteArray(8192)
                    var read: Int
                    var downloaded = 0L
                    var lastPercent = -1
                    while (input.read(buf).also { read = it } != -1) {
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val pct = (downloaded * 100 / total).toInt()
                            if (pct / 10 > lastPercent / 10) {
                                lastPercent = pct
                                onProgress("下载识别模型 $pct%")
                            }
                        }
                    }
                }
            }
        }

        onProgress("正在解压模型…")
        val destDir = File(context.filesDir, "models").also { it.mkdirs() }
        ZipInputStream(BufferedInputStream(zip.inputStream())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(destDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { fos ->
                        val buf = ByteArray(8192)
                        var read: Int
                        while (zis.read(buf).also { read = it } != -1) {
                            fos.write(buf, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        zip.delete()

        if (!File(dir, "conf/model.conf").exists()) {
            throw Exception("模型解压后缺少配置文件，请重试")
        }
        onProgress("离线模型就绪")
        dir
    }

    fun deleteModel(context: Context, lang: String) {
        modelDir(context, lang).deleteRecursively()
    }
}
