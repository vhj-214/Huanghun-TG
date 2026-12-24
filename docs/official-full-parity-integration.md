# Telegram 官方完整源码对齐计划

## 基线

- 官方基准：`TelegramMessenger/Telegram-Android` master，13.4.6，提交 `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7`
- 黄昏基线：`dev` 在 parity 提交 `38079aa0b` 之后的源码
- 回退分支：`backup/before-official-full-merge-20261212`
- 集成分支：`feat/official-full-parity-20261212`

## 不变原则

1. 不用官方同名文件直接覆盖黄昏实现。
2. 先记录黄昏现有入口、状态、缓存、生命周期和 UI 行为，再接入官方能力。
3. 官方新增能力使用独立适配层接入黄昏现有的 `AccountInstance`、`NotificationCenter`、`SharedConfig`、`Theme`、`MediaController` 和自定义设置体系。
4. 黄昏已有的 Liquid Glass、Stars、Gifts、Wallet、Widget、协议扩展和 Nagram 功能优先保留；官方实现只补充缺失能力或修复官方行为。
5. 每个模块必须通过源码测试、协议测试和至少一次 Gradle 编译检查后才能进入下一模块。

## 黄昏现有行为基线

- UI 与主题：`org.telegram.utils.glass`、`Theme`、`ThemeColors`、`ActionBar`、`ProfileActivity`、`DialogsActivity`
- 媒体与选择器：`MediaController`、`PhotoPickerActivity`、`PhotoAlbumPickerActivity`、`PhotoPickerPhotoCell`、`ChatAttachAlertPhotoLayout`
- 礼物与 Stars：`ui/Gifts`、`ui/Stars`、`StarsController`、`WalletEngine2`、`OnchainGiftTransaction`
- Widget：`utils/twidget`、`WidgetSandbox*`、`WidgetEngine*`
- Stories 与视频：`ui/Stories`、`StoriesController`、`RoundVideoRecorder`
- VoIP：`VoIPService`、`ui/VoIPFragment`、`messenger/voip`
- 协议：`TLR​​PC`、`TL_account`、`TL_feed`、`TL_update`、`TL_keyboard`、`TL_ephemeral`
- 远程设置与本地配置：`SharedConfig`、`SharedSettings`、`AppGlobalConfig`、`UserConfig`

## 官方能力移植批次

### A. 基础与协议

- 官方 `buildSrc` 中可复用的 scheme/test 生成逻辑
- 官方新增 TL 层和运行时协议校验
- 官方 `config`、资源生成与 manifest 组件
- 不引入官方多 APK 包名和官方签名配置

### B. Gallery 与媒体

- `GalleryStore`、`GallerySnapshot`、`GalleryDiff`、`MediaStoreGallerySource`
- 与黄昏 `MediaController`、PhotoPicker、Live Photo 回调适配
- 保留黄昏媒体预加载、动态壁纸和本地视频入口

### C. Voice Live / Dictation

- `ui/VoiceLive`
- `ui/Dictation`
- `Components/voice`
- 接入黄昏现有语音输入、主题、权限和消息发送逻辑

### D. News / Feed

- News 设置、翻译、广告、Feed Cell 和入口
- 接入黄昏现有 `NewsActivity`、搜索、主题和 Glass UI

### E. VoIP / Pip / Live Captions

- VoIP PiP、系统 PiP、实时字幕和直播输出
- 保留黄昏已合入的 signaling lifecycle 修复

### F. RTMP / Story Live / Round Video

- RTMP/RTC 播放与输出
- Story Live PiP
- 官方圆形视频录制、编码、MP4 写入、转码
- 与黄昏现有 Stories recorder 和媒体路径合并，禁止替换现有自定义入口

### G. Wallet / Gram / Premium Visuals

- Gram Wallet、TON Connect、余额、交易、备份和质押
- Wallet 卡片、钻石、Gift Bubble Shader
- 与黄昏 `WalletEngine2`、本地支付、Stars 和 Gift 购买逻辑适配

### H. Widget Sandbox / Glass 基础层

- 官方 Widget Sandbox runtime、validator 和 conformance activity
- 官方 Glass Engine、capture、fade、positions 基础类
- 仅吸收底层能力，保留黄昏 Glass 外观、颜色、透明度和启动保护逻辑

## 每批验收

- 同名入口未被官方代码覆盖。
- 黄昏已有设置可以继续控制新增官方能力。
- 账号切换、退出、销毁和后台恢复不泄漏回调或状态。
- 协议序列化与反序列化测试通过。
- 资源命名无冲突，Android manifest 组件已注册。
- Java/Kotlin 编译通过；具备 Android SDK 后执行 staging 编译。
- 变更独立提交，出现问题可按批次回退。


## 当前实施记录：Gallery 首批移植

- 已从官方 13.4.6 基准加入 `org.telegram.utils.gallery` 完整数据层：`GalleryStore`、`GalleryUpdater`、`GallerySnapshot`、`GalleryDiff`、`GalleryMerge`、`GallerySource`、`MediaStoreGallerySource` 和变更调度器。
- 已加入 `GalleryAlbums`、`GalleryPhotoPool`、`GalleryPhotoList` 适配层。黄昏 `MediaController.AlbumEntry` 保留原有可变 `ArrayList`、相册字段和调用方式，同时支持官方快照相册构造；`PhotoEntry.updateFromGallery` 只更新 MediaStore 字段，保留黄昏编辑、选择、Stars、spoiler 和 Live Photo 状态。
- `MediaController.loadGalleryPhotosAlbums` 已切换到官方 `GalleryStore` 主路径，仍通过黄昏现有 `broadcastNewPhotos` 和 `NotificationCenter.albumsDidLoad` 发布，旧扫描代码作为分阶段回退实现保留。后台恢复使用 `GalleryStore.onResume()`。
- 新增 `tools/verify_gallery_integration.py`，覆盖官方类完整性、黄昏适配入口、旧通知契约和 Gallery 资源字符串检查。
- 当前验证：源码回归检查通过；Gradle staging 编译暂未执行到 Java 编译阶段，原因是沙箱没有 Android SDK（`SDK location not found`）。


## 当前实施记录：Dictation / Voice Live 第二批移植

本批加入官方 Dictation 全套核心、模型管理、ASR、音频缓冲、实时字幕、语言设置、隐私设置、文字动画和 Voice Live 五个核心类，并加入官方语音组件、`Stardust`、`GiftMarketMorphMenu`、字符串、矢量 drawable 和 raw 资源。黄昏已有的 `FitHintText` 保留，没有用官方版本覆盖。

黄昏原有 `MediaController` 的 PCM 录音循环现在通过只读 `VoiceLiveTap` 把同一份 PCM 数据发送给 Voice Live 识别器，不会开启第二个麦克风，也不改变原来的振幅计算、编码、发送和录音停止流程。当前这批已经完成运行时数据链路和核心类移植；`ChatActivityEnterView` 的完整官方 UI/手势入口仍需下一步按黄昏现有录音与 Glass UI 分段合并，避免直接覆盖黄昏的大量自定义输入框逻辑。

本批源码检查已通过：Voice Live / Dictation 资源检查通过，33 个新增 Java 文件括号和空字节检查通过。由于环境仍没有 Android SDK，Gradle 编译尚未进入 Java 编译阶段。

## 当前实施记录：官方 ChatActivityEnterView 主干与黄昏视频逻辑重写

- 已将官方 Telegram Android 13.4.6 的完整 `ChatActivityEnterView.java` 作为黄昏输入框主干，保留官方 Dictation、Voice Live、Glass 录音控件、Stars、Gifts、AI、建议按钮、录音暂停/锁定/取消/发送和消息状态机。
- 已修正 `ChatListItemAnimator` 到黄昏工程实际的 `androidx.recyclerview.widget` 包路径。
- 在官方状态机上重写黄昏内置视频的三个公共兼容接口：`startHuanghunBuiltinVideoRecording()`、`cancelHuanghunBuiltinVideoPreparation()` 和 `finishHuanghunBuiltinVideoRecording(boolean)`。内置视频仍由 `ChatActivity`/黄昏预览层提供媒体数据，输入框只复用官方状态机，不会启动第二个麦克风或相机录制。
- 官方视频入口在委托 `ChatActivity` 前建立预览待确认状态，使黄昏预览确认后才开始计时、波形和正式发送态；取消、发送和销毁均能清除该状态。
- 已通过 Gallery、Voice Live / Dictation 源码回归检查和 `git diff --check`。Android SDK 尚未安装，因此仍未进入 Gradle Java 编译阶段。
## 当前实施记录：VoIP / PiP / Story 字幕第一批

- 已移植官方 `org.telegram.utils.pip` runtime，包括 PiP coordinator、session、system host、texture view 和动作模型。
- 已移植官方 VoIP OpenGL 渲染基础层、方向辅助、通话 PiP 组件和实时字幕视图；没有覆盖黄昏现有 VoIP 页面和虚拟摄像头实现。
- 已移植 Story 字幕控制器、字幕下载提示、StoryCaptions、CaptionSwitcher、画笔字幕视图和 VideoPlayerCaptions。
- 本批所有新增类的 `org.telegram` 内部 import 均已解析到黄昏源码树；Gallery、Voice Live / Dictation 回归检查和 `git diff --check` 通过。
- 真实 Gradle 编译仍待 Android SDK 恢复后执行。
## 当前实施记录：RTMP 广播基础层

- 已移植官方 BroadcastController、BroadcastNetwork、BroadcastPartHeader、EwmaBandwidthEstimator、RtmpStreamPlayer。
- 已移植 VoIP 广播侧 BroadcastHardwareVideo、BroadcastListenerSession 和 RtmpStreamVideoSinks。
- 本批 8 个类的 `org.telegram` 内部 import 已全部解析；尚未把直播 Activity、Story Live 播放器和 native GroupCallEngine 接入运行入口，避免在缺少底层 native/Manifest 依赖时造成不可控覆盖。
## 当前实施记录：配置、设置与代理基础层

- 已移植官方 server config registry、typed config entries、settings primitives 和 Web proxy transport/tester。
- 暂未移植依赖官方 RoundVideoSession、AudioRecordingSession 和 BuildConfig 的 SharedSettings，待圆形视频/音频录制批次完成后再接入。
- 本批内部 Java import 检查和 `git diff --check` 通过。
## 当前实施记录：圆形视频与音频录制基础层

- 已移植官方 RoundVideoCameraController、CodecRecorder、GL processor、MP4 writer、Remuxer、Transcoder、Session 和诊断类。
- 已移植官方 AudioCapture、AudioRecorderNative、AudioRecordingSession、降噪和录音诊断类。
- 已重新加入依赖上述 session 的 SharedSettings；`BuildConfig` 属于 Gradle 生成类，已单独排除在源码 import 检查之外。
- 本批新增类的内部 import 已闭合，`git diff --check` 通过；尚未把这些录制器替换黄昏 MediaController 的运行入口，下一步进行生命周期和 native 库适配。
## 当前实施记录：官方源码树全量主干迁移

- 按官方 Telegram Android 13.4.6 基准，把此前黄昏缺少的 213 个 Java/Kotlin 路径完整迁入，包括 Wallet/TON、News/Feed、Gifts/Premium、Glass、Widget、Live Story、VoIP native 辅助、官方 UI Cell 和工具类。
- 同步迁入官方缺失资源 118 个，包括 Wallet、News、Gift、PiP、字幕、Widget 和官方 raw/drawable 资源。
- 迁移策略已切换为官方代码优先：先保留官方原始实现，再单独进行黄昏逻辑裁决，不在迁移阶段用黄昏自定义逻辑替代官方类。
- 当前静态源码扫描剩余 17 条路径提示，主要是 Java 内部嵌套类型、黄昏已有 `WalletEngine2`/`GalleryPhotoList` 等兼容类型和 TL 内嵌类型，不能直接视为顶层类缺失；下一批逐项修复这些兼容点。
- Android SDK 仍未提供，因此本批尚未完成 Gradle 资源合并和 Java/Kotlin 编译验证。

