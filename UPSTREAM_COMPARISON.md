# 黄昏客户端与 Telegram 官方源码差异审计

**黄昏源码：** `vhj-214/Huanghun-TG`，分支 `dev`，提交 `53db0a77e719a4548f84eb402a8ce3cb0e8b781b`（2026-12-03）。
**官方源码：** `DrKLO/Telegram`，分支 `master`，提交 `378037ad3c81fe838d8e16fbf3af0b4b58e9f0df`，仓库标注 Telegram 13.4.0（2026-12-01）。
**仓库状态：** 两端都是完整 Git 历史，均非 shallow clone；黄昏仓库 5 个声明的子模块、官方仓库 28 个子模块均已初始化。官方仓库中另有 2 个被上游标记为跳过的嵌套 `test262` 测试夹具未初始化（非 Android 客户端构建依赖）。比较按上述固定提交复现，不代表以后移动的分支尖端。

## 摘要

黄昏客户端不是只落后于官方 Telegram 分支。它基于 Nagram/Nekogram 等派生生态，大量修改 UI、协议、存储、网络、VoIP、Android 清单和构建系统，并有一批已接入的定制功能。官方源码中有若干适合评估的新增功能，但两边无共同 Git 历史，且大量核心文件已经分叉；正确方法是以官方新增实现为参考，按功能块合并，再恢复/适配黄昏定制逻辑，而不是整文件覆盖。

本次是源码静态审计，并在后续续作中进行协议层候选实验。没有用户原消息样本，因此不能确认 Widget 是用户线上问题的唯一根因。八个模块差异见下文；代码路径均相对于 `TMessagesProj/src/main/`，行号以列出的固定提交为准。

## 高优先级候选

| 优先级 | 差异/候选 | 用户影响与判断 | 合并原则 |
|---|---|---|---|
| P0（根因候选，待样本确认） | 官方 Layer 235 新增 `TL_messageMediaWidget`，黄昏目前 Layer 228 且没有聊天 Widget 沙箱呈现链 | 显式 `TL_messageMediaUnsupported` 文案与用户反馈一致；Widget 是 Layer 228→235 唯一新增 `MessageMedia` 类，故为最强候选，但无原消息 constructor/TL 样本不能断言唯一根因。 | 必须迁移完整安全依赖闭包：TL、`MessageObject`、rich layout/cell、隔离 service/AIDL、JNI/CMake 子模块与 runtime bundle；保留黄昏 TL/CMake/JNI/Manifest 定制，不以普通 WebView 替代。 |
| P1 | 官方 `quote_rich` 富文本回复引用 | 官方 `TLRPC` 有 `quote_rich` 字段并调用 `RichQuote.fillFlat`，另有富文本引用适配与渲染；黄昏已有 `quote_text`、`quote_entities`、`quote_offset` 普通引用链，但未见 `quote_rich` 等价字段。不能说黄昏没有引用功能，而是缺少官方新增的 rich-text 表达/处理链。 | 先对照 TL 层、rich text 到 entities 的扁平化、发送/草稿及渲染；逐项兼容黄昏自定义 `TLRPC`，不可覆盖整个 `TLRPC.java`、消息 cell 或发送类。需旧消息和服务端往返测试。 |
| P1 | 官方 unread-only 会话过滤 | 官方 `MessagesController` 有 `dialogsUnreadOnly` 状态、`loadUnreadOnlyFilters`、`setFilterUnreadOnly` 及排序重建；黄昏有自己的本地过滤器，数据语义不同。不能将两者视为等价。 | 保留黄昏过滤器与本地 ID/持久化语义，把官方未读过滤作为独立能力评估；测试文件夹、论坛主题、会话同步与排序。 |
| P1 | 黄昏口令保护聊天访问闭包 | 黄昏 `HuanghunPrivacyFolderHelper` 有口令校验、锁定/延迟重置，`ChatActivity` 有若干入口拦截；静态结果不能证明通知、搜索、分享、导航恢复等所有旁路均受保护。 | 先审查并覆盖所有到达聊天内容的路径，再考虑调整，不应覆盖/删除现有保护代码。 |
| P2 | 官方录音 V2 与圆视频录制链 | 官方有 `AudioRecordingSession`、`AudioRecorderV2Controller`、`RoundVideoSession` 等并集成进录音流程；黄昏未见等价录制链。属于跨类、高验证成本候选。 | 追踪开始、暂停、完成、文件落盘、上传及失败清理后拆块移植；保留黄昏自定义相机/视频流程。 |
| P2 | 消息 cell 组件化 | 官方把联系人、投票、音频、链接预览、事实核查等绘制/交互拆为小组件；黄昏的大量逻辑仍集中在大型 `ChatMessageCell`。双方均有无障碍节点能力，不能说黄昏没有 TalkBack 支持。 | 按组件及修复逐块移植；回归绘制、点击命中、复用状态、动画与 TalkBack。 |
| P2 | 官方 `AiAlways` 会话级 AI 编辑偏好 | 官方 `AiEditorAlert` 集成 `AiAlways`，在当前官方提交中黄昏未见对应调用。 | 先对照黄昏 AI 编辑器的 TL/API、状态持久化和 UI，再做兼容。 |

上述优先级是后续实现顺序建议，不表示已合并。Widget 当前是用户批准继续迁移的候选；`quote_rich` 等为独立后续改进，不能仅复制上游类文件。

## 八大模块差异

### 1. 协议、消息数据与网络

- 官方 `messenger/RichQuote.java` 及 `TLRPC` 中 `quote_rich` 解析、序列化和 `RichQuote.fillFlat` 集成，可把富文本引用映射到普通引用字段供旧 UI 处理。黄昏同类 `TL_messageReplyHeader` 有普通引用字段/实体，但没有 `quote_rich` 字段和对应填充链。黄昏仍然具备普通引用：`SendMessagesHelper.java`、`MediaDataController.java`、`MessageObject.java`、`ChatMessageCell.java` 都处理 `quote_text/entities/offset`。
- 官方有仅显示未读会话过滤及排序逻辑；黄昏提供本地聊天过滤器，两套语义/状态不能直接替代。
- 黄昏 `MessagesStorage` 有 Ephemeral Messages 存取，官方同路径未见旧类型对应存储；需保留/迁移表结构、事务、删除清理和生命周期。
- 下载策略不同：官方 `DownloadRequestPacer` 请求节流；黄昏 `FileLoadOperation` 对吞吐采样并调节并发。需联合调优而非删除其一。
- `TLRPC`、`MessagesController`、`MessagesStorage`、`ConnectionsManager`、`FileLoadOperation` 均有较大差异；协议层和存储层严禁整文件替换。

### 2. 聊天、对话列表、消息交互

- 官方将消息 cell 的多种绘制和交互职责拆分为 `ChatMessageAudio`、`ChatMessageLinkPreview`、`ChatMessageFactCheck`、`ChatMessagePoll`、`ChatMessageAccessibilityNodeProvider` 等类；黄昏对应大量逻辑集中在 `ChatMessageCell.java`。官方 `ChatMessageCell` 约 24.6k 行，黄昏约 30.4k 行，整文件覆盖风险极高。
- 双方都存在语音转写入口、事实核查、Premium/Stars 锁定提示和消息无障碍节点提供器；不应误报为一方完全没有这些功能。
- 可把上游 cell 分拆、无障碍改进作为维护性候选，重点验证状态清理、消息复用、触摸命中与辅助技术。

### 3. 媒体、文件、相机、通话

- 官方录音 V2/圆视频录制类与集成链在黄昏对应目录未见同等实现，属高成本候选。
- 黄昏有虚拟摄像头（用本地视频库素材作为通话画面）、`VideoPlayer` 播放失败后尝试其它质量档，以及自定义 VoIP 信令缓存/路由；这些不是可被上游更新顺便删掉的“旧代码”。
- VoIP 设备路由、WebRTC/native 调用都应成组回归；播放切档需验证错误回调、surface 生命周期及循环重试。

### 4. 设置、账号、隐私、安全

- 双方都有 Passkey、密码、隐私设置和会话管理；差异主要是 gating/交互，不是功能从无到有。黄昏的 Passkey 和邮箱登录入口固定显示，官方会依据构建能力、SDK 和账号/服务端配置显示。
- 黄昏新增 `UserConfig` 账号隐藏状态 API；仅有持久化实现证据，不能据此断言完整 UI 行为均已接通。
- 黄昏会话页在服务器会话未返回时合成本地会话卡片，并有图库二维码登录入口；官方使用 loading 占位、相机扫码。二维码授权令牌解析和错误状态需回归。
- 官方部分观察者改成弱引用；可单独审查生命周期，不宜和设置功能大改捆绑。

### 5. UI 组件、动画与主题

- 官方新增 `PillMenu` 并在聊天输入控件接入；黄昏有自有 overlay 结构，需解析 menu host / glass source 依赖后适配。
- 官方 `AiAlways` 已与 `AIEditorAlert` 会话级偏好联动。
- 黄昏 Liquid Glass 已接入 `AlertDialog`、`BottomSheet`、`Theme` 和对话行；官方也有不同的 blur/glass 实现，不能互相整文件替换。
- 官方 `ThemeRevealView` 有组件实现，但本次未找到调用点；只能称可复用组件，不能宣称官方当前已启用某个主题切换流程。

### 6. 黄昏/Nagram/Nekogram 扩展

黄昏有调用点与实现佐证的派生能力包括：多供应商 LLM 翻译、本地消息反应覆盖、口令保护聊天、特别关心聊天、本地视频预览/录制、虚拟摄像头，以及协议制作等功能。它们散布在 `tw/nekomimi/nekogram`、`xyz/nextalone/nagram`、`com/Huanghun` 与 `org/telegram` 宿主类，不能只复制新增包或覆盖宿主类。合并时需保护 API key、确认本地反应不会意外发网络请求，并审计隐私聊天的访问闭包。

### 7. Android 资源、本地化与 Manifest

- 官方源码有 Wallet/Gram、听写隐私说明及听写入口等已被 UI 类调用的新增资源；若移植需同时搬入相关实现、所有字符串 fallback 和资源，不可只拷 drawable。
- 官方清单包含 `tc` 与 `ton://transfer` intent-filter；黄昏有自有 `tonsite`/Nagram/KeePassDX 处理逻辑，不能假设其完全替代外部 URI 路由。
- 黄昏自定义 launcher icon、联系人 MIME/account type、协议制作相关全盘文件权限、位置/闹钟等 Manifest 声明。系统权限应核验用途、Android 版本行为与商店政策；联系人身份值需在 Manifest、XML 与 Provider 代码保持一致。

### 8. Gradle、JNI/NDK、原生库、CI

- 官方 `TMessagesProj` 为 library、多模块配置；黄昏改为单应用 APK，配置了 ABI splits/nativeTarget、签名/产物命名及 GitHub Actions。黄昏 minSdk 27、Java/Kotlin 21、NDK 27.2，官方基线较低（源码配置 minSdk 23、Java 17）；这会影响旧设备兼容性。
- 黄昏增加 Prisma native 语法高亮桥，并改造本地库布局/构建路径；`jni.c` 初始化序列与 FFmpeg JNI 调用也不同。JNI/native 不应只移植单个 CMake 条目或库路径。
- Gradle、CMake、`jni.c` 和 CI 含黄昏应用包名、签名、ABI 与产物契约，不能以官方文件整段覆盖。需至少通过 Java/Kotlin 构建、目标 ABI native 构建及启动/播放烟测后再合并。

## 建议的合并规程

1. 固定官方提交作为本轮上游基线；每次上游更新保存提交号和路径级差异。
2. 对候选功能列清楚协议字段、UI入口、存储状态、资源/权限、后台任务及测试项，先判定是否已有黄昏等价行为。
3. 先以官方对应实现为参照，按功能块移植；随后逐条恢复黄昏的定制条件、配置键、调用点和本地状态。不要复制/覆盖核心大文件。
4. 每一项单独运行格式/静态检查和最小构建；协议、存储、隐私、通话、JNI 另设回归清单。未运行设备测试时明确标注“未验证”。
5. 审计报告记录已知差异，但不能替代真正的功能合并。未构建且未通过目标 ABI 的代码不得推送作为修复完成版。

## 协议提示根因复核与 Widget 候选

### 黄昏提示触发点

- 黄昏 `TLRPC.LAYER` 在 `TLRPC.java:74` 为 228；`TLRPC.java:57843-57845` 将 constructor `0x9f84f49e` 明确解析为 `TL_messageMediaUnsupported`。消息文本随后在 `MessageObject.java:6078-6079` 及 `:6531-6532` 取 `R.string.UnsupportedMedia2`；资源原文位于 `values/strings.xml:3882`，与用户看到的提示对应。
- 因而这个提示表示消息对象已收到可识别的 unsupported 媒体类型，不等同于本地遇到任意未知 constructor。旧 Layer 客户端导致服务端下发兼容用 unsupported 媒体是强候选解释；仍缺实际消息样本/constructor，不能把它认定为唯一根因。

### 官方版本差异与候选根因

- 黄昏仓库 `vhj-214/Huanghun-TG` 提交 `53db0a77e719a4548f84eb402a8ce3cb0e8b781b` 的 `TLRPC.LAYER` 为 228；官方仓库 `DrKLO/Telegram` 当前提交 `378037ad3c81fe838d8e16fbf3af0b4b58e9f0df` 的 Layer 为 235。可复核仓库分别为 [黄昏客户端](https://github.com/vhj-214/Huanghun-TG) 与 [Telegram 官方 Android](https://github.com/DrKLO/Telegram)。
- 经逐提交检查，官方保持 Layer 228 的准确共同协议基线是 `aac1efcb83d6575efb0c819c6ddc4ea6c8cf64e1`（官方 12.9.1，2026-08-02）；注意官方 `4e1a61...` 提交已把协议推进到 Layer 229，不能作为 228 基线。基线链接：[官方 Layer 228 提交](https://github.com/DrKLO/Telegram/commit/aac1efcb83d6575efb0c819c6ddc4ea6c8cf64e1)。
- 对官方 Layer 228 与 Layer 235 的 `MessageMedia` 类型集合逐类比较，官方新增而黄昏缺少的唯一消息媒体类是 `TL_messageMediaWidget`（constructor `0x2238f214`）。官方还保留了兼容缓存的旧 Widget constructors `0xa831bf37` 与 `0xb7ed7b0d`。Widget 通过 `payload` 携带内容、公开/聊天数据、查询能力、尺寸及 Widget ID 等字段；完整呈现依赖官方 `WidgetMedia` 和隔离沙箱，不应以普通 WebView 替代。
- 官方 `MessageObject` 对 `TL_messageMediaUnsupported` 返回资源 `UnsupportedMedia2`；该资源英文原文是 “This message is not supported on your version of Telegram. Please update to the latest version.” 这与用户反馈的中文提示高度对应。故 Widget 是本次最强根因候选：客户端若仍只声明 Layer 228，服务器可能按旧层返回 unsupported 媒体。但没有原始消息样本/constructor 或服务器响应包，不能把它表述为唯一确定根因。
- 官方 13.2.0 提交 `55356b2a7b7e6d3d5ec188b54f0ce3e05c5e9601`（[提交链接](https://github.com/DrKLO/Telegram/commit/55356b2a7b7e6d3d5ec188b54f0ce3e05c5e9601)）带入 Widget 安全引擎；官方当前源码包含 `TMessagesProj/src/main/java/org/telegram/utils/twidget/` 及 JNI 子模块 `TMessagesProj/jni/twidget/nova`（`a0d05ea...`）、`twidget`（`21f54c...`）、`widget-sandbox`（`8cc075...`）。修复需同时合并协议解码、消息对象/绘制/缓存调用点及沙箱依赖；仅改 Layer 数字不构成修复。

## Widget 安全呈现的完整迁移闭包（只读复核）

- 官方 TL 分发表位于 `TLRPC.java:59590-59597`；当前 `TL_messageMediaWidget` 字段/读写位于 `:67378-67438`，还需兼容 Layer 233 和更早旧形态（`:67441`、`:67466` 起）。最小 schema 变更不能只有 constructor ID。
- 官方消息语义/布局链包括 `MessageObject.java:6316,6784,6896,8973-8990`、`utils/twidget/WidgetMedia.java:290-349`、`ui/Components/RichWidgetBlock.java:33-44,114,265-283`、`WidgetSandboxPlayer.java` 以及 `ChatMessageCell.java:2319-2393` 等气泡布局/生命周期调用点；只解析 TL 而不接入 rich block、cell 和状态缓存仍不能完整显示。
- 运行时安全链还依赖 `org.telegram.utils.twidget` 的 Java 类群、`src/main/aidl/org/telegram/utils/twidget/IWidgetEngine*.aidl`、Manifest 中的 preload 与 isolated services、`jni/CMakeLists.txt:256-264`、Widget JNI bridge/validator、三个精确版本的 native 子模块，以及 `assets/WidgetSandbox/WidgetJS` 下的生产 bundle。官方 launcher 桌面小组件与黄昏已有聊天 Widget 不是同一功能；普通 WebView 也不能替代隔离进程/资源 gate/受控 bridge。
- 黄昏目前未见上述聊天 Widget 同名实现；其 Prisma/Boost/C++17 构建和 JNI/CMake、私有 TLRPC、Manifest 配置均须保留。迁移应向黄昏原配置增量加入 targets、服务和资源，而非整文件覆盖官方版本。
- 验证至少分协议序列化往返、MessageObject/storage 状态、rich layout/cell 回收与布局、隔离服务/Binder/native bundle、全部目标 ABI 构建、malformed/超大 payload 与真实 Layer 235 样本端到端回归。无失败消息 constructor/原始 TL 时，只能称 Widget 是高概率候选，不能宣称已修复该条线上消息。

## 2026-12-04 迁移续作与验证状态

用户已确认没有可供比对的原始消息样本，并要求继续按 Widget 候选迁移；这表示候选功能获准继续，不表示根因已证实。首版本地修改在黄昏 `TLRPC.java` 中加入当前 Widget constructor 路由及当前/Layer 233/旧格式类（`0x2238f214`、`0xa831bf37`、`0xb7ed7b0d`），保留黄昏 Layer 228。该 116 行 TL 候选已通过 `./gradlew :TMessagesProj:compileStagingJavaWithJavac --no-configuration-cache`，但它不是完整修复，也不会单独让服务器按 Layer 235 下发 Widget。

续作中曾尝试把官方 Layer 235 `TLRPC` 并入黄昏并恢复 47 个黄昏独有/兼容类型。尽管修正了第一轮新增类型缺失，整工程仍出现 159 个 Javac 错误，主要涉及 `TL_update`、黄昏 `ReplyMarkup`/旧键盘类型、bot verification 类型及既有调用点。为避免留下不可构建状态，已撤回这次全量协议替换及临时 `TL_iv`、`TL_bots`、`TL_aicompose`、`TL_wallet`、`RichQuote` 集成，恢复黄昏源码定制。当前工作树只有 `TLRPC.java` 修改与本报告；`git diff --check` 通过。

**迁移状态：** 当前仅有可编译的 Widget TL 候选，`MessageObject`、富布局/cell、沙箱/AIDL、JNI/CMake 子模块、runtime bundle、消息存储和功能状态尚未迁移。因此不能称为 Widget 已修复，也不应以 Layer 235 数字单独规避兼容问题。只有完成应用级安全依赖闭包并重新做协议、Java、native/ABI、APK、端到端验证后，才可称为完整修复。

修复前基线 APK：`TMessagesProj/build/outputs/apk/staging/Huanghun-v16.2-1263-arm64-v8a.apk`（184,399,650 字节，SHA-256 `d91d929115f9cb90e21bd6e97a1460975e8432a17b1367b4934ed4429671657d`），包名 `com.Huanghun`，版本 `16.2/1263`，min SDK 27、target SDK 36；已验证含 3 个 arm64 原生库、zip 对齐和 v2 签名。此 APK 仅作迁移前基线，不是修复包。


### 2026-12-04 02:58 本地 V8 候选构建

按用户最新指示，对当前可编译候选执行 `:TMessagesProj:assembleStaging -PnativeTarget=arm64-v8a`，构建成功。新产物 `/home/ubuntu/Huanghun-TG/TMessagesProj/build/outputs/apk/staging/Huanghun-v16.2-1263-arm64-v8a.apk` 大小 184,399,608 字节，SHA-256 `228b78fa07750e4e27cef95760d1a6239b3d4441ad021a50e420d6a6c61392a7`；`aapt` 确认 `com.Huanghun`、`16.2/1263`，仅包含 `arm64-v8a` 的 3 个 native 库；本地 staging APK 的 v2 签名验证及 zipalign 检查通过。构建脚本已恢复 `local.properties` 为 SDK 路径配置。这个 APK 含可编译的 Widget TL 候选，但仍缺应用级 Widget 安全呈现闭包；不要把它当成完整修复包。GitHub `dev` push 工作流将默认构建并上传四 ABI Staging artifact；该 184 MB 本地 APK 被 `.gitignore` 忽略，不直接提交进 Git 历史。
