# AI对话SDK技术方案

## 1. 概述

### 1.1 项目背景与目标

AndroidDemo 项目中的语音对话功能模块（AI对话）实现了一套完整的"语音输入 → 实时转文字 → AI对话 → 流式文字/语音回复"流程。项目支持两种实现方式：

- **AI对话SDK版（AiChatActivity）**：使用讯飞 SparkChain SDK 进行语音识别
- **AI对话API版（AiChatApiActivity）**：使用讯飞 WebSocket API 进行语音识别

两种版本均通过 MiniMax 大模型 API 实现 AI 流式对话功能。

### 1.2 功能描述

```
用户语音输入 → [录音模块] → PCM 16kHz 16bit 音频数据
                                    ↓
                          [ASR 语音识别模块]
                                    ↓
                              识别文字结果
                                    ↓
                          [MiniMax API 流式对话]
                                    ↓
                              AI 流式文字回复
                                    ↓
                          [TTS 语音合成]（可选）
                                    ↓
                              语音/文字回复展示
```

核心功能流程：
1. **录音采集**：使用 AudioRecord（SDK版）或 MediaRecorder（API版）采集音频
2. **语音转文字（ASR）**：通过讯飞 SDK 或 WebSocket API 将语音转为文字
3. **AI 对话**：将识别文字发送给 MiniMax API，获取流式 AI 回复
4. **结果展示**：以流式方式展示 AI 文字回复，支持语音播放

## 2. 技术架构

### 2.1 整体架构

```
┌─────────────────────────────────────────────────────────────┐
│                      UI 层（Activity）                       │
│  AiChatActivity / AiChatApiActivity / MessageAdapter        │
├─────────────────────────────────────────────────────────────┤
│                      业务逻辑层                              │
│  MiniMaxApiService（AI对话）| SparkChainIatService（SDK版） │
│  XfyunIatService（API版）  | PcmAudioRecorder（录音）       │
├─────────────────────────────────────────────────────────────┤
│                      第三方 SDK 层                           │
│  讯飞 SparkChain SDK | 讯飞 IAT WebSocket API | MiniMax API│
└─────────────────────────────────────────────────────────────┘
```

### 2.2 核心模块划分

| 模块 | 职责 | 对应文件 |
|------|------|----------|
| **录音模块** | 采集 PCM 音频数据（16kHz 16bit） | `PcmAudioRecorder.java` |
| **ASR SDK版** | SparkChain SDK 语音识别 | `SparkChainIatService.java`, `SparkChainManager.java` |
| **ASR API版** | 讯飞 IAT WebSocket 语音识别 | `XfyunIatService.java` |
| **AI对话** | MiniMax 流式对话 | `MiniMaxApiService.java` |
| **消息数据** | 消息结构定义 | `VoiceMessage.java` |
| **消息适配器** | RecyclerView 消息展示 | `MessageAdapter.java` |
| **UI** | 页面实现 | `AiChatActivity.java`, `AiChatApiActivity.java` |

## 3. Android SDK版实现（讯飞SparkChain）

### 3.1 录音模块：AudioRecord PCM 16kHz 16bit

**文件**：`PcmAudioRecorder.java`

**音频参数**：
- 采样率：16000 Hz
- 采样深度：16 bit
- 声道：单声道（MONO）
- 编码格式：PCM 原始数据
- 每帧时长：40ms = 1280 字节

**核心代码**：
```java
public class PcmAudioRecorder {
    public static final int SAMPLE_RATE = 16000;
    public static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    public static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    // 每帧 40ms = 16000 * 0.04 * 2 = 1280 字节
    public static final int FRAME_SIZE = 1280;

    public interface RecordCallback {
        void onStart();
        void onFrameData(byte[] data, int frameIndex);  // 每帧数据回调（40ms）
        void onComplete(String filePath, int totalFrames);
        void onError(String errorMessage);
    }

    public void startRecording(String outputPath, RecordCallback callback) {
        int minBufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        audioRecord = new AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
        );
        audioRecord.startRecording();
        // 启动录制线程，按帧读取并回调
    }
}
```

**特点**：
- 直接录制 PCM 原始数据，无需编码转换
- 每帧（40ms）回调一次，支持实时流式识别
- 使用单缓冲区和单线程，资源占用低

### 3.2 ASR模块：SparkChain SDK 初始化、配置、回调

**文件**：`SparkChainManager.java`（SDK 初始化）, `SparkChainIatService.java`（识别服务）

**SDK 初始化**：
```java
public class SparkChainManager {
    private static final String APP_ID = "6ddfba69";
    private static final String API_KEY = "0184ea607ba31353f9fefa328b05b85c";
    private static final String API_SECRET = "ZjM3OGQ4ZTE0NDY0MzkxMzZiODc3NjQx";

    public static synchronized void init(Context context) {
        SparkChainConfig config = SparkChainConfig.builder()
                .appID(APP_ID)
                .apiKey(API_KEY)
                .apiSecret(API_SECRET)
                .workDir(context.getFilesDir().getAbsolutePath());
        SparkChain.getInst().init(context, config);
    }
}
```

**语音识别服务**：
```java
public class SparkChainIatService {
    private ASR mAsr;

    public void startRecognize(IatCallback callback) {
        mAsr = new ASR();
        mAsr.language("zh_cn");
        mAsr.domain("iat");
        mAsr.accent("mandarin");

        mAsr.registerCallbacks(new AsrCallbacks() {
            @Override
            public void onResult(ASRResult result, Object usrTag) {
                int status = result.getStatus();
                String text = result.getBestMatchText();
                if (status == 0) {
                    // 开始
                } else if (status == 1) {
                    // 中间结果（部分识别）
                    callback.onResult(text);
                } else if (status == 2) {
                    // 最终结果
                    callback.onComplete(text);
                }
            }

            @Override
            public void onError(ASRError error, Object usrTag) {
                callback.onError(error.getErrMsg());
            }
        });

        mAsr.start(null);
    }

    public void writeAudio(byte[] audioData) {
        mAsr.write(audioData);  // 实时写入 PCM 数据
    }

    public void stopRecognize(boolean immediate) {
        mAsr.stop(immediate);  // immediate=true: 立即停止不等结果
    }
}
```

**识别流程**：
1. 调用 `startRecognize()` 启动识别会话
2. PCM 录音器每帧数据通过 `writeAudio()` 实时写入 SDK
3. SDK 通过回调返回部分识别结果（status=1）和最终结果（status=2）
4. 调用 `stopRecognize()` 停止识别

### 3.3 AI对话模块：MiniMax 流式对话

**文件**：`MiniMaxApiService.java`

**API 配置**：
- API 地址：`https://api.minimaxi.com/v1/text/chatcompletion_v2`
- 模型：`MiniMax-M2`
- 流式响应：启用

**核心代码**：
```java
public class MiniMaxApiService {
    public interface StreamingCallback {
        void onStart();
        void onDelta(String text);       // 流式文本片段
        void onComplete(String fullText);
        void onError(String errorMessage);
    }

    public void sendStreamChat(String userMessage, StreamingCallback callback) {
        JSONObject requestBody = new JSONObject();
        requestBody.put("model", "MiniMax-M2");
        requestBody.put("stream", true);

        JSONArray messages = new JSONArray();
        JSONObject userMsg = new JSONObject();
        userMsg.put("role", "user");
        userMsg.put("content", userMessage);
        messages.put(userMsg);
        requestBody.put("messages", messages);

        Request request = new Request.Builder()
                .url("https://api.minimaxi.com/v1/text/chatcompletion_v2")
                .addHeader("Authorization", "Bearer " + API_KEY)
                .post(RequestBody.create(...))
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onResponse(...) {
                // 解析 NDJSON 流式响应
                // 每行一个 JSON 对象，提取 choices[0].delta.content
                BufferedReader reader = new BufferedReader(new InputStreamReader(response.body().byteStream()));
                String line;
                while ((line = reader.readLine()) != null) {
                    JSONObject obj = new JSONObject(line);
                    String content = obj.optJSONArray("choices")
                        .optJSONObject(0)
                        .optJSONObject("delta")
                        .optString("content");
                    mainHandler.post(() -> callback.onDelta(content));
                }
                mainHandler.post(() -> callback.onComplete(fullText));
            }
        });
    }
}
```

### 3.4 核心代码示例

**AiChatActivity（SDK版）完整流程：
```java
public class AiChatActivity extends AppCompatActivity {
    private PcmAudioRecorder pcmAudioRecorder;
    private SparkChainIatService sparkChainIatService;
    private MiniMaxApiService miniMaxApi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai_chat);

        // 初始化 SDK
        SparkChainManager.init(this);
        miniMaxApi = new MiniMaxApiService();
    }

    // 开始语音识别
    private void startVoiceRecognitionWithSdk() {
        // 1. 创建 PCM 录音器
        pcmAudioRecorder = new PcmAudioRecorder();
        currentPcmPath = PcmAudioRecorder.generateFilePath(getCacheDir());

        // 2. 启动录音（每帧数据实时传给 SDK）
        pcmAudioRecorder.startRecording(currentPcmPath, new RecordCallback() {
            @Override
            public void onFrameData(byte[] data, int frameIndex) {
                // 实时写入 SDK
                if (sparkChainIatService != null && sparkChainIatService.isRecognizing()) {
                    sparkChainIatService.writeAudio(data);
                }
            }

            @Override
            public void onComplete(String filePath, int totalFrames) {
                sparkChainIatService.stopRecognize(true);
            }
        });

        // 3. 启动语音识别
        sparkChainIatService.startRecognize(new IatCallback() {
            @Override
            public void onComplete(String fullText) {
                // 4. 识别完成，调用 AI 对话
                if (!fullText.isEmpty()) {
                    addUserMessage(fullText);
                    sendToMiniMaxApi(fullText);
                }
            }
        });
    }

    // 发送 AI 对话
    private void sendToMiniMaxApi(String userMessage) {
        miniMaxApi.sendStreamChat(userMessage, new StreamingCallback() {
            @Override
            public void onDelta(String text) {
                // 流式更新 UI
                pendingAiMessage.text += text;
                adapter.notifyItemChanged(position, "text_update");
            }

            @Override
            public void onComplete(String fullText) {
                pendingAiMessage = null;
            }
        });
    }
}
```

## 4. Android API版实现（讯飞WebSocket）

### 4.1 与SDK版的区别

| 对比项 | SDK 版（AiChatActivity） | API 版（AiChatApiActivity） |
|--------|-------------------------|----------------------------|
| 语音识别 | SparkChain SDK | 讯飞 IAT WebSocket API |
| 录音方式 | AudioRecord 直录 PCM | MediaRecorder 录 M4A |
| 实时性 | 实时流式识别（边录边识别） | 先录后识别（需转 PCM） |
| 音频格式 | PCM 16kHz 16bit | M4A (AAC) 后转 PCM |
| SDK 依赖 | 需要集成 SparkChain SDK | 仅需网络权限 |
| 适用场景 | 实时性要求高，需离线能力 | 快速集成，无需 SDK |

### 4.2 适用场景

- **SDK 版适用**：需要低延迟实时识别、有离线识别需求、已集成讯飞 SDK
- **API 版适用**：快速原型开发、不想集成 SDK、服务器端已实现可复用

### 4.3 API版录音与识别流程

```java
public class AiChatApiActivity extends AppCompatActivity {
    private XfyunIatService xfyunIatService;

    // 1. 使用 MediaRecorder 录音（M4A 格式）
    private void startRecording() {
        mediaRecorder = new MediaRecorder();
        mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        mediaRecorder.setAudioSamplingRate(16000);
        mediaRecorder.setAudioEncodingBitRate(64000);
        mediaRecorder.setOutputFile(currentAudioPath);
        mediaRecorder.prepare();
        mediaRecorder.start();
    }

    // 2. 停止录音后，转换为 PCM
    private void startVoiceRecognition(String m4aPath) {
        XfyunIatService.convertM4aToPcm(m4aPath, pcmPath, new ConversionCallback() {
            @Override
            public void onComplete(String pcmPath) {
                // 3. 调用讯飞 IAT WebSocket 识别
                recognizeWithXfyun(pcmPath);
            }
        });
    }

    // 4. 讯飞 WebSocket 识别
    private void recognizeWithXfyun(String pcmPath) {
        xfyunIatService.recognize(pcmPath, new IatCallback() {
            @Override
            public void onComplete(String fullText) {
                // 5. 识别完成，调用 AI 对话
                sendToMiniMaxApi(fullText);
            }
        });
    }
}
```

**讯飞 IAT WebSocket API**：
```java
public class XfyunIatService {
    private static final String IAT_URL = "wss://iat-api.xfyun.cn/v2/iat";

    public void recognize(String pcmFilePath, IatCallback callback) {
        // 1. 生成鉴权 URL
        String authUrl = assembleAuthUrl(IAT_URL, API_KEY, API_SECRET);

        // 2. 建立 WebSocket 连接
        webSocket = client.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(...) {
                // 3. 发送音频数据（按帧发送，每帧 40ms）
                sendAudioData(pcmFilePath);
            }

            @Override
            public void onMessage(String text) {
                // 4. 解析识别结果
                handleIatResult(text);
            }
        });
    }

    // 构建讯飞 IAT 协议帧
    private String buildFrameJson(String data, String status) {
        // status: 0=第一帧，1=中间帧，2=最后一帧
        return "{\"common\":{\"app_id\":\"" + APP_ID + "\"},\"" +
               "\"business\":{\"language\":\"zh_cn\",\"domain\":\"iat\"," +
               "\"accent\":\"mandarin\",\"sample_rate\":\"16000\"}," +
               "\"data\":{\"status\":" + statusCode + "," +
               "\"audio\":\"" + data + "\"}}";
    }
}
```

## 5. iOS版实现方案（讯飞iOS SDK）

### 5.1 讯飞 iOS SDK 集成方式

iOS 平台使用讯飞 iOS SparkChain SDK，主要通过 CocoaPods 集成：

```ruby
# Podfile
pod 'SparkChain', '~> 1.0.0'
```

SDK 初始化与 Android 类似，需要配置 appID、apiKey、apiSecret。

### 5.2 录音实现（AVAudioEngine）

iOS 使用 `AVAudioEngine` 进行录音，比 Android 的 AudioRecord 稍有不同：

```swift
class AudioRecorder {
    private let audioEngine = AVAudioEngine()
    private let sampleRate: Double = 16000

    func startRecording(outputPath: String, callback: @escaping RecordCallback) {
        let inputNode = audioEngine.inputNode
        let recordingFormat = inputNode.outputFormat(forBus: 0)

        inputNode.installTap(onBus: 0, bufferSize: 1280, format: recordingFormat) { buffer, time in
            // buffer 包含 PCM 数据
            let channelData = buffer.floatChannelData![0]
            let frameLength = Int(buffer.frameLength)

            // 转换为 byte 数组
            var pcmData = Data()
            for i in 0..<frameLength {
                var sample = Int16(channelData[i] * 32767)
                pcmData.append(Data(bytes: &sample, count: 2))
            }

            // 回调每帧数据
            callback.onFrameData(pcmData)
        }

        audioEngine.prepare()
        try audioEngine.start()
    }

    func stopRecording() {
        audioEngine.inputNode.removeTap(onBus: 0)
        audioEngine.stop()
    }
}
```

**关键差异**：
- iOS 使用 `AVAudioEngine`，Android 使用 `AudioRecord`
- iOS 需要申请麦克风权限（`NSMicrophoneUsageDescription`）
- iOS 录音格式通常为 Float，需要转换为 Int16 PCM

### 5.3 ASR 实现（SparkChain iOS SDK）

```swift
import SparkChain

class SparkChainIatService {
    private var asr: ASR?

    func startRecognize(callback: @escaping IatCallback) {
        asr = ASR()
        asr?.language = "zh_cn"
        asr?.domain = "iat"
        asr?.accent = "mandarin"

        asr?.registerCallbacks { result, userTag in
            if result.status == 0 {
                // 开始
            } else if result.status == 1 {
                // 部分结果
                callback.onResult(result.bestMatchText)
            } else if result.status == 2 {
                // 最终结果
                callback.onComplete(result.bestMatchText)
            }
        } onError: { error in
            callback.onError(error.errMsg)
        }

        asr?.start(nil)
    }

    func writeAudio(_ data: Data) {
        asr?.write(data)
    }

    func stopRecognize(immediate: Bool) {
        asr?.stop(immediate)
    }
}
```

### 5.4 与 Android 版本的差异点

| 差异项 | Android | iOS |
|--------|---------|-----|
| 录音 API | AudioRecord | AVAudioEngine |
| SDK 初始化 | `SparkChain.getInst().init()` | `SparkChain.getInst().init()` |
| 回调方式 | 异步回调在主线程 | 异步回调在主线程 |
| 权限申请 | `Manifest.permission.RECORD_AUDIO` | `NSMicrophoneUsageDescription` |
| 音频格式 | Int16 PCM | Float → Int16 PCM |
| 项目构建 | Gradle + AGP | Xcode + CocoaPods |

## 6. HarmonyOS版实现方案

### 6.1 讯飞 HarmonyOS SDK 支持情况

讯飞已推出 HarmonyOS SDK，支持语音识别（IAT）、语音合成（TTS）等能力。HarmonyOS SDK 封装在 `iflytek.hsp` 包中，通过 npm 或直接集成到项目中。

### 6.2 录音实现（PAudioRecorder）

HarmonyOS 使用 `audio` 模块进行录音：

```typescript
import audio from '@ohos.multimedia.audio';

class AudioRecorder {
    private audioRecorder: audio.AudioRecorder;

    async startRecording(outputPath: string, callback: RecordCallback) {
        let audioStreamInfo = {
            samplingRate: 16000,
            channels: audio.AudioChannel.MONO,
            sampleFormat: audio.AudioSampleFormat.SAMPLE_FORMAT_S16LE,
            encodingType: audio.AudioEncodingType.ENCODING_TYPE_RAW
        };

        let audioCapturerOptions = {
            streamInfo: audioStreamInfo,
            capturerMode: audio.CapturerMode.CAPTURER_MODE_SYNC
        };

        this.audioRecorder = await audio.createAudioRecorder();
        await this.audioRecorder.start(audioCapturerOptions);

        // 读取录音数据
        let buffer = await this.audioRecorder.read(1280);
        callback.onFrameData(buffer);
    }

    async stopRecording() {
        await this.audioRecorder.stop();
        await this.audioRecorder.release();
    }
}
```

### 6.3 ASR 实现

讯飞 HarmonyOS SDK 调用方式与 Android 类似：

```typescript
import iflytek from '@iflytek/sparkchain';

class SparkChainIatService {
    private asr: iflytek.ASR;

    async startRecognize(callback: IatCallback) {
        this.asr = new iflytek.ASR();
        this.asr.language = "zh_cn";
        this.asr.domain = "iat";
        this.asr.accent = "mandarin";

        this.asr.on('result', (result) => {
            if (result.status === 1) {
                callback.onResult(result.bestMatchText);
            } else if (result.status === 2) {
                callback.onComplete(result.bestMatchText);
            }
        });

        this.asr.on('error', (error) => {
            callback.onError(error.errMsg);
        });

        await this.asr.start();
    }

    writeAudio(data: ArrayBuffer) {
        this.asr.write(data);
    }

    async stopRecognize(immediate: boolean) {
        await this.asr.stop(immediate);
    }
}
```

### 6.4 与 Android 版本的差异点

| 差异项 | Android | HarmonyOS |
|--------|---------|----------|
| 录音 API | `AudioRecord` | `audio.AudioRecorder` |
| SDK 格式 | JAR/AAR | HSP 包 |
| 语言 | Java/Kotlin | ArkTS/TypeScript |
| 权限申请 | `ohos.permission.RECORD_AUDIO` | `ohos.permission.RECORD_AUDIO` |
| 回调方式 | 异步回调 | Promise/async-await |
| IDE | Android Studio | DevEco Studio |

## 7. 三端对比

### 7.1 功能对比表

| 功能 | Android SDK版 | Android API版 | iOS | HarmonyOS |
|------|--------------|---------------|-----|-----------|
| 实时录音 | ✅ AudioRecord | ⚠️ 先录后识别 | ✅ AVAudioEngine | ✅ PAudioRecorder |
| 实时 ASR | ✅ 流式识别 | ❌ 需转 PCM | ✅ 流式识别 | ✅ 流式识别 |
| SDK 集成 | ✅ SparkChain SDK | ❌ 仅 HTTP | ✅ SparkChain SDK | ✅ SparkChain SDK |
| 离线识别 | ✅ 支持 | ❌ 不支持 | ✅ 支持 | ✅ 支持 |
| 流式对话 | ✅ MiniMax | ✅ MiniMax | ✅ MiniMax | ✅ MiniMax |
| 语音播放 | ✅ MediaPlayer | ✅ MediaPlayer | ✅ AVPlayer | ✅ AVPlayer |
| 代码复用 | - | 高（协议相同） | 中（语言不同） | 中（协议相同） |

### 7.2 API 差异

| API 差异 | Android | iOS | HarmonyOS |
|----------|---------|-----|----------|
| 录音参数设置 | `AudioRecord.getMinBufferSize()` | `AVAudioSession` 配置 | `AudioStreamInfo` |
| 音频格式 | `ENCODING_PCM_16BIT` | `kAudioFormatLinearPCM` | `SAMPLE_FORMAT_S16LE` |
| SDK 初始化 | `SparkChain.getInst().init(context, config)` | `SparkChain.getInst().init(config)` | `new SparkChain(config)` |
| ASR 调用 | `asr.start(params)` | `asr.start(params)` | `asr.start()` |
| 数据写入 | `asr.write(audioData)` | `asr.write(audioData)` | `asr.write(buffer)` |
| 识别结果回调 | `AsrCallbacks.onResult()` | 闭包/Callback | 事件监听 |

### 7.3 代码组织差异

**Android**：
```
app/src/main/java/com/example/androiddemo/ai/
├── AiChatActivity.java        # SDK版页面
├── AiChatApiActivity.java     # API版页面
├── SparkChainIatService.java  # SDK语音识别
├── XfyunIatService.java        # API语音识别
├── PcmAudioRecorder.java       # PCM录音器
├── MiniMaxApiService.java      # AI对话服务
├── VoiceMessage.java          # 消息数据类
└── MessageAdapter.java         # RecyclerView适配器
```

**iOS**：
```
ios/AIChat/
├── AIChatViewController.swift       # SDK版页面
├── AIChatApiViewController.swift    # API版页面
├── SparkChainIatService.swift        # SDK语音识别
├── XfyunIatService.swift             # API语音识别
├── AudioRecorder.swift               # 录音器
├── MiniMaxApiService.swift           # AI对话服务
└── Models/
    └── VoiceMessage.swift            # 消息模型
```

**HarmonyOS**：
```
entry/src/main/ets/pages/ai/
├── AiChatPage.ets                   # SDK版页面
├── AiChatApiPage.ets                # API版页面
├── SparkChainIatService.ts          # SDK语音识别
├── XfyunIatService.ts               # API语音识别
├── AudioRecorder.ts                  # 录音器
└── MiniMaxApiService.ts             # AI对话服务
```

## 8. 注意事项

### 8.1 讯飞凭据管理

**硬编码凭据（仅用于 Demo）**：
```java
// SparkChainManager.java
private static final String APP_ID = "6ddfba69";
private static final String API_KEY = "0184ea607ba31353f9fefa328b05b85c";
private static final String API_SECRET = "ZjM3OGQ4ZTE0NDY0MzkxMzZiODc3NjQx";
```

**生产环境建议**：
1. **凭据加密存储**：将 API Key/Secret 加密存储在服务器端或使用 Android Keystore
2. **不暴露在客户端**：通过后端代理请求讯飞 API，避免前端暴露凭据
3. **定期更换**：生产环境应定期更换凭据
4. **使用环境变量**：CI/CD 流程中通过环境变量注入凭据

### 8.2 音频格式要求

讯飞 ASR 对音频格式有严格要求：

| 参数 | 要求值 |
|------|--------|
| 采样率 | 16000 Hz |
| 采样深度 | 16 bit |
| 声道 | 单声道（Mono） |
| 编码 | PCM（原始数据）或 16kbps AAC |
| 每帧时长 | 40ms = 1280 字节 |

**常见问题**：
- 录音采样率不是 16000Hz → 识别准确率下降
- 使用了立体声（Stereo）→ 需要转换为单声道
- 音频文件有静音前缀 → 可能影响识别起始

### 8.3 SDK 初始化时机

**推荐时机**：
```java
// 方案1：Application 中初始化
public class MyApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        SparkChainManager.init(this);
    }
}

// 方案2：首个 Activity 中延迟初始化
public class MainActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 首次使用时初始化
        if (!SparkChainManager.isInitialized()) {
            SparkChainManager.init(this);
        }
    }
}
```

**注意事项**：
- SDK 只需初始化一次，整个应用生命周期复用
- 确保在调用 ASR 相关功能前已完成初始化
- 可通过 `SparkChainManager.isInitialized()` 检查初始化状态

### 8.4 权限申请

**Android 权限**：
```xml
<!-- AndroidManifest.xml -->
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.INTERNET" />
```

```java
// 运行时权限申请
if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
    ActivityCompat.requestPermissions(this,
            new String[]{Manifest.permission.RECORD_AUDIO},
            REQUEST_AUDIO_PERMISSION);
}
```

**iOS 权限**：
```xml
<!-- Info.plist -->
<key>NSMicrophoneUsageDescription</key>
<string>需要使用麦克风进行语音识别</string>
```

**HarmonyOS 权限**：
```json
<!-- module.json5 -->
"requestPermissions": [
  {
    "name": "ohos.permission.RECORD_AUDIO"
  }
]
```

### 8.5 其他注意事项

1. **录音超时处理**：设置最大录音时长，避免持续录音消耗资源
2. **网络状态检查**：流式对话需要稳定网络，建议添加网络状态提示
3. **后台录音限制**：Android 10+ 对后台录音有限制，需使用前台服务
4. **音频焦点管理**：录音时应释放音频焦点，避免与其他音频冲突
5. **内存泄漏防护**：Activity 销毁时应停止录音和识别，释放资源

---

*文档版本：1.0*
*最后更新：2026-05-11*
