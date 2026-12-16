# 重写台账：speech 模块 + trace-cli

方法：先按现有行为写规格测试，再手写新实现（不照旧代码逐行翻译，不保留上游注释和非公开标识符）；
公开 API 不变；持久化格式（TTSProviderSetting / ASRProviderSetting 的类名、@SerialName、字段名、默认值）一律不变。
旧测试保留作等价检查。

## 已删除（无人使用）
| 路径 | PR | 依据 |
|---|---|---|
| trace-cli/（整个目录） | 块 S1 | 仓库内无任何引用（CI、Gradle、脚本都不用），只是给 ai 模块录 SSE 回放样本的开发工具；已录好的样本不受影响 |
| speech/src/test/.../ExampleUnitTest.kt、speech/src/androidTest/.../ExampleInstrumentedTest.kt | 块 S1 | Android Studio 模板占位测试 |
| TTSProvider.promptGuidance、TTSManager.getPromptGuidance、MiMoTTSProvider 的提示词 | 块 S1 | 全仓无调用方（从未接入 system prompt） |

## 已重写
| 文件 | PR | 新测试 |
|---|---|---|
| tts/provider/TTSProviderException.kt | 块 S1 | SimpleVendorCallsTest.retryable_statuses |
| tts/model/TTSRequest.kt、tts/model/TTSResponse.kt | 块 S1 | SimpleVendorCallsTest.audio_value_equality_is_by_content |
| tts/provider/TTSProvider.kt、tts/provider/TTSManager.kt | 块 S1 | 编译 + 各厂商测试 |
| tts/provider/TTSProviderSetting.kt（只重写注释与样板，声明逐字段不变） | 块 S1 | TTSProviderSettingFormatTest（逐个钉死默认值编码后的 JSON） |
| tts/provider/providers/OpenAI、Groq、XAI、ElevenLabs、FishAudio + 新共用 SpeechCalls.kt | 块 S1 | SimpleVendorCallsTest（URL、请求头、JSON 请求体） |

| tts/provider/providers/Gemini、MiniMax、Qwen、Step、MiMo、Volcengine、System；SpeechCalls.kt 增加流式通用部分 | 块 S2 | StreamingVendorCallsTest（请求形状、流式解析、错误码）；保留旧 MiMoTTSProviderTest |
| tts/controller：TextChunker、TtsSynthesizer、TtsAudioContainer、AudioPlayer、TtsController；tts/model/PlaybackState；重试辅助函数移到 SynthesisRetry.kt（CLmA 自己写的，原样保留） | 块 S3 | TextChunkerSpecTest（分段规则、WAV 头）；保留 TtsControllerAwaitWithRetryTest |
| asr：ASRController、ASRState、ASRVoiceTurn、AudioAmplitude、ASRProviderSetting（声明逐字段不变）；新 MicrophoneCapture（各家共用的录音循环）、MicPermission | 块 S4 | ASRProviderSettingFormatTest（钉死持久化 JSON、音量换算）；保留旧 ASRProviderSetting*Test、ASRVoiceTurnTest |
| asr/providers：VolcengineASRProtocol、VolcengineASRController、OpenAIRealtimeASRController；新 RealtimeProtocol.kt（OpenAI Realtime 事件解析与拼接） | 块 S4 | RealtimeProtocolTest；保留旧 VolcengineASRProtocolTest |
| asr/providers：DashScopeASRController、DashScopeStreamingASRController、MiMoASRController、StepASRController；新 SegmentedRecognizer.kt（MiMo/Step 共用的分段上传逻辑） | 块 S5 | SegmentedAndTaskProtocolsTest（端点、指令 JSON、事件解析、分段、Step SSE 解析） |

## 跳过
- tts/net/SpeechHttp.kt：已由另一路在 #726（app/utils helpers 块）重写，不再重复改。
- speech/build.gradle.kts、AndroidManifest.xml、.gitignore：只是构建配置和空清单，没有业务逻辑，保持原样。

## 行为上的细微差别（有意为之，均不影响结果）
- 请求 JSON 里的小数改用 kotlinx 编码：0.7f 发成 0.7（原来经 org.json 转 double 发成 0.699999988079071）。
- 各厂商请求不再填写从没人读取的 AudioChunk.metadata。
- HTTP 客户端改为每次请求时从 SpeechHttp 取，这样 App 启动后装好的代理设置一定生效（原来在厂商对象创建时取一次）。
- 块 S2：所有 SSE 流式厂商（MiniMax、MiMo、Volcengine）统一用不限长度的缓冲接收事件（原来只有 Volcengine 这样做），音频突发时不会丢包。
- 块 S2：Qwen/Gemini 的 base64 改用 java.util.Base64（MIME 解码器，容忍换行），与原 android.util.Base64.DEFAULT 等价。
- 块 S2：MiniMax 流里只要 data.audio 存在就播放，不再要求每条事件都带 status/ced 字段；空音频片段直接跳过。
- 块 S4：OpenAI Realtime 同时有多段未完成的识别草稿时，按开始先后拼接（原来用 ConcurrentHashMap，顺序不固定）。
- 块 S4：Realtime 错误事件里没有 message 时显示默认文案（原来会显示空字符串）。
- 块 S5：MiMo/Step 在用户主动停止录音时，不再可能短暂显示“录音失败”（原来录音循环被停掉时没判断是否已取消）。
- 块 S5：Step 的 SSE 文本提取里遇到 JSON null 时跳过（原来会把字符串 "null" 当成识别结果）。
