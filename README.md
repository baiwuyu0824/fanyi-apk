# 实时字幕 APP（Android）

实时捕获**其他 App 正在播放的声音**，转成文字，并把日语/英语等外语音轨翻译成中文显示在屏幕上，可选悬浮窗叠加在视频 App 之上。

**语音识别完全离线、免费、零密钥**——用 Vosk 本地模型，音频不出本机。翻译为可选，需要时接 DeepSeek。

技术链路：

```
其他App播放的音频
  → Android AudioPlaybackCapture（MediaProjection 授权）
  → 16kHz PCM 流（200ms/帧）
  → Vosk 离线识别（本机，零密钥零费用）
  → DeepSeek Chat API 翻译（可选，外→中）
  → 界面字幕 + 悬浮窗字幕
```

## 一、先看清能做到什么、做不到什么

这是 Android 系统级限制，不是 APP 本身的 bug，请务必先读：

| 场景 | 能否捕获 | 说明 |
| --- | --- | --- |
| X(Twitter)、视频 App、浏览器、普通音乐/播客、游戏 | 通常可以 | 音频 usage 为 `USAGE_MEDIA`/`USAGE_GAME`，默认允许捕获 |
| YouTube、Netflix、部分版权视频 App | **不行** | 播放方设置 `allowAudioPlaybackCapture="false"`，系统禁止任何非系统应用捕获 |
| 微信语音/通话、电话、会议 App、X 的 Spaces/语音通话 | **不行** | 音频 usage 为 `USAGE_VOICE_COMMUNICATION`，不在可捕获范围 |
| 系统提示音、闹钟 | 不行 | usage 不匹配 |

只能捕获**本机扬声器中、同一用户配置文件下**其他 App 播放的音频。不能捕获麦克风输入（如需听周围人说话，那是另一个功能，需要改造音频采集源）。

## 二、准备工作

1. **Android 10 及以上**的真机（minSdk 29）。模拟器通常没有 MediaProjection 音频捕获，请用真机。
2. **Android Studio**（Koala 或更新版本，需支持 AGP 8.5 / JDK 17）。
3. **DeepSeek 账号**（https://platform.deepseek.com）—— **仅翻译需要**
   - 想看外语视频的中文译文 → 注册后充值（最低几元），创建 API Key（`sk-` 开头）。
   - 用 `deepseek-flash` 模型翻译，价格约 $0.15/百万输入 token，几千句字幕成本极低。
   - 如果不需要翻译（只看中文视频，或选「关闭翻译」），**完全不用注册任何账号、不用填任何密钥**。

> 关于「为什么识别不用云 API 了」：Vosk 是开源离线识别引擎（Apache 2.0），有中/英/日小模型（40–48MB），直接吃 16kHz PCM 流，支持边说边出中间结果。识别全程在本机完成，无密钥、无费用、无音频上传。代价是离线小模型准确率低于云端大厂服务，且一次只能识别一种语言（需预先选定），详见第九节。

## 三、编译与安装

本机（写这份文档的机器）没有 Java/Gradle/Android SDK，所以**没有预编译 APK**，需要在装有 Android Studio 的电脑上编译：

1. 打开 Android Studio → `Open` → 选择本目录 `RealtimeSubtitle/`。
2. 首次打开会下载 Gradle 8.7 和依赖（含 Vosk AAR），等待同步完成（需要网络）。
3. 手机开启「开发者选项 → USB 调试」，用数据线连接电脑。
4. 点击工具栏 ▶ 运行，选择你的真机，APP 会自动安装。

命令行方式（已配置好 Android SDK 时）：

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 四、使用步骤

1. 打开 APP → 点「设置」：
   - **识别语言**：听日语视频选「日语」，英语选「英语」，中文选「中文普通话」。（Vosk 单语种模型，需预先选对）
   - **翻译目标**：看外语视频选「翻译成中文」并填 DeepSeek Key；选「关闭翻译」则零密钥零费用。
   - 需要悬浮字幕 → 打开开关（首次会跳转到授权页，请允许「显示在其他应用上层」）。
   - 点「保存配置」。
2. 回到主页 → 点「开始捕获」：
   - 首次会下载所选语言的离线模型（约 50MB，之后离线可用，状态栏会显示下载进度）。
   - 授予「麦克风」和「通知」权限（Android 13+）。
   - 弹出系统录屏授权框 → 点「立即开始」。
3. 切到目标视频 App 播放，字幕会出现在本 APP 界面和悬浮窗中。
4. 点「停止」结束，或在通知栏中停止服务。

## 五、流量与费用

- **语音识别**：完全免费。首次下载模型约 50MB 是一次性流量，之后识别全程离线、零流量、零费用。
- **翻译**（可选）：DeepSeek `deepseek-flash` 约 $0.15/百万输入 token，短句字幕成本极低；需账户有余额。
- 音频流**只在本机处理，不上传**；仅译文请求发往 DeepSeek `api.deepseek.com`。DeepSeek Key 只存本机 SharedPreferences。

## 六、常见问题

- **点了开始却捕获不到声音**：大概率目标 App 禁止了音频捕获（见第一节表格），或录屏授权时没勾选允许录制。可换 X 或其他视频 App 测试。
- **提示"模型下载失败"**：检查网络；模型来自 `alphacephei.com`（Vosk 官方站）。下载一次后即可离线用。
- **提示"识别语言不对 / 识别不出"**：Vosk 是单语种模型，确认设置里选的语言与视频一致；小模型对嘈杂环境、背景音乐、口音较敏感。
- **译文一直显示原文**：DeepSeek Key 未填或账户无余额（HTTP 402）；到 platform.deepseek.com 充值后重试。或翻译目标选了「关闭翻译」。
- **字幕延迟**：正常约 0.5–1.5 秒（采集 200ms + 本地识别 + 翻译）。中间结果先显示原文，整句识别完成后补上译文。
- **Android 14+ 授权失效**：系统会在每次会话结束或用户手动关闭后撤销 MediaProjection，重新点「开始捕获」即可。

## 七、代码结构

```
app/src/main/java/com/pcxx/realtimesubtitle/
├── MainActivity.kt           主页：权限、MediaProjection 授权、服务启停
├── SettingsActivity.kt       设置页：识别语言、翻译配置
├── AppConfig.kt              SharedPreferences 配置存储
├── PlaybackAudioCapturer.kt  系统播放音频捕获（AudioPlaybackCapture）
├── VoskAsr.kt                Vosk 离线识别（PCM 送入、中间/定稿结果回调）
├── ModelManager.kt           离线模型检查/下载/解压
├── Translator.kt             DeepSeek Chat API 翻译（deepseek-flash，关闭思考模式）
├── SubtitleService.kt        前台服务：编排捕获→识别→翻译→广播
├── SubtitleOverlay.kt        悬浮字幕窗
└── SubtitleBus.kt            LiveData 字幕/状态总线
```

## 八、安全与隐私

- 语音识别**完全本地**，音频不经过任何网络，不需要任何账号。
- 仅翻译（可选）启用时，识别出的文本会发往 DeepSeek；Key 保存在 APP 私有目录，不写入代码或日志。
- APP 只请求一个域名：DeepSeek `api.deepseek.com`（且仅在开启翻译时）；另有一次性的模型下载 `alphacephei.com`。

## 九、局限（离线方案的取舍）

- **准确率**：Vosk small 模型词错率高于云端大厂识别（官方数据：中文 small 模型在 SpeechIO 测试集约 23%，日语 small 模型 CER 约 9.5%）。日常视频字幕基本可用，但专有名词、口音、多人重叠说话会出错。
- **单语种**：一次只能加载一种语言模型，看混合语种视频需手动切换并重新开始。
- **无标点**：Vosk 输出通常不带标点，字幕为连续文本。
- 若追求更高准确率，可换 Vosk big 模型（约 1GB，手机不推荐）或改回云端 ASR——但那就需要密钥和费用，与本方案「免费离线」的目标冲突。
