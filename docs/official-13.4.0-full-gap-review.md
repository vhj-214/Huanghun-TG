# Telegram 官方 13.4.0 与黄昏：完整差异审查（基于八份独立审计）

## 范围、基线与结论边界

本报告仅综合八份只读审计结果，不新增代码搜索、不修改代码，也未执行构建或设备测试。官方比较基线为 `Telegram-upstream` HEAD `378037ad3c81fe838d8e16fbf3af0b4b58e9f0df`（13.4.0 / code 7371）；黄昏 HEAD 为 `0c3ca35fa36b9d40481bf76d1b2247ee84286b24`（审计记录版本为 16.2 / code 6992）。这不是同版本、同基线的逐提交升级差异。

审计时黄昏工作树并不干净：`BuildVars.java`、`ImageLoader.java`、`LocationController.java`、`MediaController.java`、`LaunchActivity.java` 有未提交改动；另有未跟踪 `HeifMotionPhoto.java`。因此下文明确区分 HEAD 基线与当前工作树补丁。**动态照片 HEIF 解析器、Passkey API 开关、位置恢复和 CacheOutTask 清理均标记为“当前补丁待最终构建验证”；这些都不是已推送或已提交的声明。** 审计材料对 CacheOutTask 只提供了本次补丁状态/待验证提示，未给出足以判定其差异语义的双方路径与实现细节，故不推断其功能效果。

本审查不能承诺枚举所有用户可见差异：各审计覆盖的是指定模块、代表性调用链和已定位差异，不是全仓逐方法、逐设备、逐服务端行为的穷尽对比。未构建、未运行客户端、未验证真实媒体样本或服务端响应；“未确认差异”不等于“证明完全相同”。

## 一、官方新增：黄昏 HEAD 中可确认缺失或弱化的功能

### 1. 私聊呼叫建立窗口内的信令缓冲与精准投递 — P1，部分缺失

- **差异：** 官方在呼叫 native 实例尚未就绪时，按 call ID 暂存信令包（最多 256 个），实例 attach 后回放并在 detach 时清理；黄昏只在条件满足时立即投递，否则静默丢弃。不是私聊信令整体缺失。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/messenger/voip/VoIPService.java:1526-1531`；更新路由 `messenger/MessagesController.java:20817-20822`。
- **官方路径：** `voip/VoIPService.java:1657-1699`（缓冲、attach、回放、清理）；`messenger/MessagesController.java:17818-17825`。
- **依赖/风险：** 依赖更新先于本地加密媒体实例建立到达；特定时序下密钥交换或连接初始化可能失败、重连不稳，不代表所有呼叫失败。未经压力或运行时验证。

### 2. native 下载队列的按字节预算调度 — P1，缺失

- **差异：** 官方增加按 DC 和请求大小类别累计的运行中下载字节预算，并根据活动请求重算；普通账户和 Premium 有不同上限，小型/零字节控制请求按设计不被预算阻塞。黄昏已有限制请求数量等调度，但未发现等价字节预算路径。
- **黄昏路径：** `TMessagesProj/jni/tgnet/ConnectionsManager.cpp` 的 `processRequestQueue`；审计未发现 `DownloadRequestBudget.h`、`getDownloadSize`、`RequestFlagSmallDownload` 对应预算调用链。
- **官方路径：** `TMessagesProj/jni/tgnet/DownloadRequestBudget.h:7-32`；`ConnectionsManager.cpp:2484-2489, 2749-2756, 2918-2924`。
- **依赖/风险：** 依赖 `TL_api_request.downloadSize`、下载请求标志、Premium 状态和队列重调度。并发大文件下载时缺少官方的字节级资源控制，可能增加网络/内存压力。仅据 native 主调度路径审计，未运行验证。

### 3. FilePathDatabase 查询安全性与游标释放 — P2，局部实现缺陷

- **差异：** 数据库及路径映射并未缺失；差异是黄昏若干路径查询拼接 SQL 字符串，且一条查询未在 `finally` 释放游标，而官方用占位符绑定并释放资源。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/messenger/FilePathDatabase.java`：约 `:371` 的 `isFileInDatabase` 路径查询、约 `:428` 的按路径元数据查询；前者上下文约 `:365-390`，后者约 `:420-445`。
- **官方路径：** 同文件对应查询以 `WHERE path = ?` 绑定参数并在 `finally` 调用 `cursor.dispose()`。
- **依赖/风险：** 路径含 SQL 特殊字符时可能导致查询错误或语义变化；游标未释放可能积累资源。没有运行时复现，报告为可由源码确认的实现弱化，不断言必然触发。

### 4. 主题切换揭示的柔边与主题图标过渡 — P3，视觉层弱化

- **差异：** 黄昏主题切换、截图和圆形 reveal 主流程已存在；缺的是官方 `ThemeRevealView` 的软边遮罩和新旧主题图标层过渡细节，不是主题数据、选择或颜色应用缺失。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java:7621-7639`（普通 `ImageView`、截图、`ViewAnimationUtils.createCircularReveal`）；主题流程延续至约 `:7649`。审计未发现 `ThemeRevealView` 类或调用。
- **官方路径：** `ui/Components/ThemeRevealView.java:21,26-33,51`；`ui/LaunchActivity.java:7677-7693`；`ui/ChatThemeBottomSheet.java:607,694-730`。
- **依赖/风险：** 只影响动画外观，不影响主题功能；需在视觉回归中验证。

### 5. 聊天内话题侧栏入口 — P2，独立导航 UI 缺失

- **差异：** 黄昏保留话题数据、常规话题页与 tabs，但缺少从聊天右侧滑入的话题侧栏及其列表、筛选/搜索交互；这些页面不是侧栏的等价替代。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java` 删除了 `TopicsSidePanel/topicsPanel`、滑动处理及 `ensureTopicsPanel()` 调用链；审计称仓库无 `ui/Components/TopicsSidePanel.java`，其他 UI 无引用。现有 `TopicsFragment`、`TopicsTabsView` 不等同于此功能。
- **官方路径：** `ui/Components/TopicsSidePanel.java:75,138,1139,1191-1219`；`ui/ChatActivity.java:10144,10405-10407`。
- **依赖/风险：** 依赖现存话题数据、`TopicsController` 和 `ChatActivity` UI。风险限于无法使用官方侧栏直达/筛选，不表示话题数据、常规页面或 tabs 整体失效。

### 6. 动态照片解析异步化 — P2，部分差异；与 HEIF parser 本身区分

- **差异：** 官方有 `loadLivePhoto(Runnable)` 后台队列、加载状态及 UI 回调；黄昏当前工作树的 `PhotoEntry.isLivePhoto()` 同步执行容器/文件/XMP 解析。黄昏的 JPEG/XMP 支持既有，HEIF parser 本身也正在补入，不能把“动态照片完全缺失”或“HEIF parser 未实现”混为一谈。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/messenger/MediaController.java:642-691`（同步 `isLivePhoto()`，含当前工作树新增解析调用）；当前工作树新增且未跟踪的 `messenger/HeifMotionPhoto.java:27-217`。
- **官方路径：** `messenger/MediaController.java:633-742`（`volatile parsedXmp`、`loadingLivePhoto`、`loadLivePhoto`/`livePhotoQueue`、UI 回调及解析）；官方调用 HEIF parser 后保留 JPEG/XMP 回退。
- **依赖/风险：** 依赖调用线程和文件大小；若 UI 首次触发解析，可能造成等待或卡顿。并发首次访问的同步/可见性也需关注。未用样本或设备验证。
- **补丁状态：** HEIF 解析器与 `MediaController.java` 接入属于**当前补丁待最终构建验证**，非已推送能力。审计对官方 HEIF 类定义是否在所查上游树中可见存在材料间冲突，故本报告不以“官方 parser 实现细节已完全验证”作为结论，只记录其调用路径及两份审计所述的实现对应关系。

### 7. 登录页自动尝试 Passkey — P2，部分策略差异

- **差异：** Passkey 注册、主动登录和管理链路均存在；黄昏屏蔽了登录视图出现时及若干备用分支的静默/自动尝试，仍保留用户主动触发入口。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/ui/LoginActivity.java:3906-3908` 将 `requestPasskey(false)` 留作注释；同文件 `:3924-3939` 保留请求方法及可触发路径。审计另指出黄昏 FPNV（Firebase Phone Number Verification）登录分支，失败/拒绝可回退 Passkey，属于定制而非缺失。
- **官方路径：** `ui/LoginActivity.java:3476-3508,3544,3596,3616` 的自动请求调用；`:3624` 起请求方法。
- **依赖/风险：** 依赖 Android Credential Manager、设备凭据和服务端支持。用户可能失去少一次主动操作的无缝体验；主动登录仍在。未做设备测试。

### 8. `getPassword` 响应旧 constructor 解码兼容 — P2，条件性兼容风险

- **差异：** 黄昏 `getPassword` 响应解码路径直接调用 `TL_password.TLdeserialize`，而该基类解码器确实含 `TL_password_layer144` 支持；但请求的 `deserializeResponse` 绕过基类版本分派，存在响应 constructor 与预期不符时的兼容风险。不是 Passkey 差异，也不能据此声称线上必然失败。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/tgnet/tl/TL_account.java:1962-1967`；同文件 `:329-339` 的旧 constructor 分派；调用方 `ui/PrivacySettingsActivity.java:870-875`。
- **官方路径：** `tgnet/tl/TL_account.java:1962-1967` 采用 `TLMethod<Password>` 并调用 `Password.TLdeserialize`，分派新旧 constructor。
- **依赖/风险：** 仅当服务端返回未由当前直接解码路径覆盖的 constructor 时影响隐私/账号安全设置加载。静态审计未证明目标运行的服务端响应类型或实际触发率，需协议测试确认。

### 9. 私聊 Passkey 自动入口及隐私设置可达策略 — P2，行为兼容待产品/服务端确认

- **差异：** 一份审计确认黄昏隐私设置不按服务端 `settingsDisplayPasskeys` 隐藏入口，且在进入管理页前要求密码状态已加载并启用两步验证；官方按服务端标志、系统能力显示入口，空列表可通过 learn sheet 进入创建。此为策略/可达条件差异，不是 Passkey 控制器或协议缺失。
- **黄昏路径：** `TMessagesProj/src/main/java/org/telegram/ui/PrivacySettingsActivity.java:518-545,757-767,882-888`。
- **官方路径：** `ui/PrivacySettingsActivity.java:501-507,732-739,871-878`；`ui/PasskeysActivity.java:335` 起 learn sheet。
- **依赖/风险：** 依赖账号密码状态和服务端 Passkey 显示/注册策略。可能改变入口可见性或阻止官方允许的创建路径，但审计无法证明服务端允许无两步验证创建；应由产品与服务端策略确认后决定。与“黄昏完整缺少 Passkey”这一错误结论严格区分。

## 二、黄昏独有行为：应明确评估并保留，不作为缺口

1. **Passkey Credential Manager 设置快捷入口。** 黄昏 `TMessagesProj/src/main/java/org/telegram/messenger/PasskeysController.java:283-293`（各审计行号略有差异）在 Android 14+ 使用 `createSettingsPendingIntent()`；`ui/PasskeysActivity.java:119-120,203` 可引导系统凭据设置。官方未见同等入口。依赖 Android API/Provider 能力；建议保留并做降级测试。
2. **Passkey app ID/hash 可配置。** 黄昏 `PasskeysController.java:157-158` 使用 `NekoXConfig.currentAppId/currentAppHash()`，区别于官方 `BuildVars.APP_ID/APP_HASH`。保留前应确认对应环境/服务端配置正确；源码审计不能确认所有部署配置。
3. **联系人同步隐私策略。** 黄昏 `PrivacySettingsActivity.java:190-194` 强制关闭并保存联系人同步；`LoginActivity` 初始化也默认 `syncContacts=false`。这是有意隐私取舍，代价是联系人发现/同步体验减少。若产品目标仍如此，应保留，不要误报为账号功能缺失。
4. **FPNV 登录分支。** 黄昏 `LoginActivity.java:3434-3633` 有 Firebase Phone Number Verification 自动登录/同意流程，并可回退 Passkey；官方对应流程未见此定制。依赖 Firebase、用户同意及服务端验证；应保留为黄昏产品差异并测试失败/取消回退。
5. **文档下载原始文件名与冲突重命名。** 黄昏 `TMessagesProj/src/main/java/org/telegram/messenger/FileLoader.java:986-992,1108-1136` 保留原始文件名并处理重名，通过 `FilePathDatabase.PathData` 关联路径；官方未见同等逻辑。利于本地识别文件，建议保留并回归路径数据库。
6. **额外 passkey UX/帮助。** 审计指出黄昏 `PasskeysActivity.java:117-124,202-203` 有 Bitwarden/KeepassDX 相关指引及设置入口；依赖外部应用/系统能力，作为定制增益保留。
7. **两步验证门槛的安全/产品意图。** 除上述可达性差异外，黄昏点击 passkey 入口前检查账号密码/安全状态（`PrivacySettingsActivity.java:518-545`）。若这是有意安全策略，应保留；不能机械照搬官方空列表创建流程。
8. **构建身份。** 黄昏 `gradle.properties` 为 `APP_VERSION_NAME=16.2`、`APP_VERSION_CODE=6992`、`APP_PACKAGE=com.Huanghun`，官方为 `13.4.0`、`7371`、`org.telegram.messenger`。这是产品/发行身份，不是功能缺失。若要覆盖安装官方应用或共用升级渠道，必须专项处理包身份与版本迁移；默认不应为“对齐版本”而改动。

## 三、差异不等于功能差异：已纠正的高风险误报

- **Passkey 主链路不缺失。** 黄昏存在 `PasskeysController.java`，有注册、Credential Manager 登录、服务器 init/finish 往返和取消处理；`PasskeysActivity.java` 有列表/新增/删除；`LoginActivity.java` 有主动登录入口；`PrivacySettingsActivity.java` 拉取列表并进入管理页；`TL_account.java` 含对象、序列化及注册/列出/删除/登录 RPC。不得把 UI 差异、自动触发策略或能力门槛写成“Passkey 整体未实现”。审计中“全仓无 PasskeysController 定义”的一份结果与多份逐路径核验直接冲突，且存在明确路径和调用链佐证，判为误报。
- **话题系统不缺失。** 黄昏保留 `TopicsController`、`TopicsFragment`、`TopicsTabsView` 等；可确认差异仅为独立聊天侧栏入口，不是论坛/话题数据及全部 UI 缺失。
- **反应与论坛代表性路径存在。** 黄昏有反应发送、设置、展示/交互代表性实现及 forum/topic 符号。审计没有逐函数证明每个分支全等，故结论为“本轮未确认该域 gap”，不能扩写成“整个消息/论坛域完全等价”。
- **私聊信令与 RTMP 基础能力存在。** 双方有私聊请求/信令 API；黄昏有正常实例存续期间的信令路径。黄昏也有依赖 native group instance 的 RTMP 分段请求/播放基础链路。官方新增的是启动窗口信令缓冲，以及独立、无 native engine 的 `RtmpStreamPlayer` 路径，不应写成“黄昏没有私聊呼叫/RTMP 直播”。
- **主题切换主流程存在。** 黄昏已有截图与 circular reveal，差异是 `ThemeRevealView` 软边遮罩/图标过渡的视觉升级，不是主题切换缺失。
- **JPEG/XMP 动态照片支持存在。** 黄昏已有 `ExifInterface.TAG_XMP`、`XmpMotionPhotoDescriptionParser`、Primary/MotionPhoto 长度、视频偏移和时间戳解析。官方 HEIF/ISOBMFF 解析属于额外容器格式识别，不是首次加入动态照片或替代 JPEG/XMP。
- **播放器与保存路径存在。** 黄昏 `PhotoViewer` 有动态照片播放参数路径；单项/批量保存及 `MediaController` 写入路径均被审计确认。不能把“未完成端到端设备测试”写成“功能缺失”。
- **HEIF 当前工作树补丁不能误算为已发布，也不能误称未做。** 工作树中未跟踪 `HeifMotionPhoto.java` 与已修改 `MediaController.java` 已在实施 parser 接入；审计对 parser 包名（旧 ExoPlayer 与 Media3）及上游类是否可见有细节分歧，但多个审计确认本地补丁内容/调用链。准确表述为：**当前补丁待最终构建验证**；不得称其已提交、已推送或进入发布构建。该新增 parser 补足 HEIF/ISOBMFF 容器解析，且需保留既有 JPEG/XMP fallback。
- **通知权限实现未确认缺失。** 两边有 Android 13+ `POST_NOTIFICATIONS` 请求、拒绝后提示/设置跳转及提示 UI 的代表性实现；这只是抽查，不构成全部权限生命周期等价证明。
- **文件名/数据库类与映射并未缺失。** 双方有路径映射和文件落盘基础；问题仅是特定 SQL 参数绑定和游标释放实现弱化，另有黄昏文件名定制。
- **版本号、行号、类重排、依赖包名不能单独当功能差异。** 黄昏 16.2 与官方 13.4.0 本就不是同版本号基线；必须落到可观察行为、实现调用链或构建/协议兼容性再分类。

## 四、尚不能确认

1. **官方 HEIF parser 来源/实现细节。** 审计材料一处称在上游全树仅找到调用、未找到类定义；其他结果声称官方同路径 parser 存在且与本地主体相同。报告据此不把 parser 的每项算法细节作为已独立验证事实。可确认的是：官方媒体入口有 HEIF 尝试与 JPEG/XMP 路径；黄昏工作树有未跟踪 parser 和接入补丁。需在后续实际 checkout/构建审查中消除该证据冲突。
2. **Passkey 服务端策略。** `NekoXConfig` app ID/hash 是否对所有环境正确、服务端是否要求先启用两步验证、`settingsDisplayPasskeys` 是否应控制黄昏入口，静态客户端审计不能裁定。
3. **旧密码 constructor 风险是否实际触发。** 代码路径有兼容差异，但实际服务器返回 constructor、触发率及失败方式未运行验证。
4. **媒体格式覆盖。** 未以真实 HEIC/Motion Photo 样本验证 `mpvd`、`meta/iinf/iloc`、XMP 项顺序、偏移编码、畸形/超大容器及时间戳边界；ExoPlayer/Media3 依赖能否在当前工程构建也待确认。
5. **VoIP、RTMP、通知及 Android 生命周期。** 未做设备/压力测试；未逐方法审计全部通话、音频路由、群组重连、各类权限、厂商推送或 PiP 生命周期。
6. **CacheOutTask 清理。** 当前补丁有此清理项，但输入审计未给出两边路径、清理对象/时机或潜在生命周期风险的足够证据，暂列待专项核对，不推断清理正确性。
7. **工作树补丁状态。** HEIF 解析器、Passkey API 开关、位置恢复、CacheOutTask 清理统一标注：**当前补丁待最终构建验证**。位置恢复审计指出 `LocationController.java:460-489,767-790` 的跨账号活动分享保护与恢复服务调用，以及 `LaunchActivity.onResume` 调用；不能把它当作上游缺口，也不代表补丁已推送。Passkey API 开关及 CacheOutTask 清理的具体实现细节未在八份结果中充分描述，故不擅自补写。

## 五、按优先级的逐项 backlog

优先级表示建议审查/工程顺序，不等同于已复现事故。

### P1

1. **补做 VoIP 信令启动窗口缓冲。** 评估在 `VoIPService` 增加按 call ID 的有限缓存、attach 后回放、detach 清理，并验证锁/队列/服务生命周期；先以时序测试重现早到包丢弃。
2. **评估 native 下载字节预算移植。** 对照 `DownloadRequestBudget` 的账户等级、DC、small request 与重算语义，补充并发下载测试、取消/重试/切 DC 测试及内存压力验证。

### P2

3. **修正 FilePathDatabase 查询实现。** 路径查询改参数绑定，确保 cursor 在全部成功/异常分支释放；加入含引号/特殊字符路径和长时间重复查询的回归测试。
4. **动态照片异步解析/加载状态。** 评估将当前同步解析改为后台队列、状态可见性和 UI 回调；验证 UI 首次访问、重复并发请求、取消/文件失效及 JPEG fallback。HEIF parser 接入本身仍需最终构建和样本验证。
5. **Passkey 可达条件与自动触发策略做产品决策。** 明确是否遵循服务端显示标记、是否保留两步验证前置门槛、是否恢复官方静默自动尝试；用真实 Credential Manager provider、无凭据、取消、跨 DC 和服务端错误测试覆盖。保留黄昏 FPNV 与设置快捷入口的回归测试。
6. **确认 `getPassword` constructor 分派。** 对 `TL_password` 与 `TL_password_layer144` 构造响应做序列化/反序列化测试，确认调用框架实际采用路径。
7. **补上聊天话题侧栏（若产品要求对齐）。** 评估侧栏滑动手势、列表/搜索、权限和窄屏冲突；依赖既有 topic 数据，不应重做话题系统。
8. **CacheOutTask 清理补丁审查。** 在明确清理的缓存种类、线程、文件句柄/数据库引用和调用时机后，补充并发/生命周期测试；仅凭本次材料不批准或否决行为。

### P3

9. **主题 reveal 视觉对齐。** 若需要官方视觉一致性，移植 `ThemeRevealView` 的软边及图标过渡；验证动画取消、旋转/分屏和主题快速切换。
10. **通知/平台能力扩大审计。** 本轮只抽查通知权限及少量平台入口；如需更强兼容保证，应覆盖相机、媒体、位置、麦克风、厂商推送及所有回调分支。
11. **包身份与发行兼容决策。** 仅在明确需要覆盖安装、版本对齐或迁移时处理 `applicationId`、签名、数据迁移和版本码；不要为了数值“匹配官方”而直接更改黄昏身份。

## 六、移植建议：可安全移植 vs 需专项工程

### 相对可安全移植（仍需常规构建/回归）

- `FilePathDatabase` 的参数绑定和游标释放：局部、边界清楚，改动前需确认现有查询 API 与 SQLite wrapper 语义。
- `ThemeRevealView` 视觉层：可作为独立 UI 组件候选，但应保留黄昏主题切换主流程并测试动画生命周期。
- VoIP signaling buffer 的概念：可参考上游有限缓存和 call ID 过滤；实现本身触及锁与呼叫生命周期，不能当作纯复制粘贴。
- 下载原始文件名、Passkey 设置快捷入口等黄昏定制应优先保留，而非因上游没有就回退。

### 需专项工程/不宜盲目移植

- **下载字节预算：** 涉及 JNI/native 请求模型、Premium 与 DC 分类、队列重调度和取消路径；需要性能与公平性测试。
- **动态照片异步化及 HEIF parser：** 涉及线程/状态/回调、ExoPlayer 与 Media3 API 差异、容器变体及文件 I/O；完成**当前补丁待最终构建验证**后仍须真实样本测试。必须保留 JPEG/XMP fallback。
- **Passkey 策略与 API 开关：** 需要对齐 Android API 能力、Credential Manager、应用身份/App ID/hash、服务端 flags、账号两步验证政策和 FPNV 流程。黄昏控制器及协议链路已存在，不能按“补缺失控制器”重写。
- **RTMP 独立播放器：** 官方相对黄昏 native group engine 路径的架构变化，涉及无引擎生命周期、独立视频 sinks、重连/音量/画中画等；仅在产品需要 engine-free 模式时专项设计。
- **包身份/版本对齐：** 可能影响覆盖安装、签名、应用数据与升级路径；不能作为普通版本号清理。
- **位置恢复与 CacheOutTask 清理：** 依赖服务生命周期、跨账号状态和资源所有权；当前补丁均待最终构建验证，先做专项代码/运行时审查再决定。

## 总结

在本次有限审计范围内，可确认的官方侧新增/弱化集中于呼叫启动时信令缓冲、native 下载字节预算、路径数据库查询健壮性、动态照片异步解析、Passkey 自动触发策略、话题侧栏、主题 reveal 细节，以及条件性密码 constructor 兼容。RTMP 独立播放器是架构差异，不是 RTMP 能力从无到有。最重要的纠错是：黄昏的 Passkey 注册/管理/主动登录主链路、JPEG/XMP 动态照片、话题主体、反应主路径、私聊信令基本链路、RTMP native 路径、通知权限处理和主题切换主流程均有审计证据表明已存在，不能误报为整体缺失。工作树正在实施的 HEIF 解析器、Passkey API 开关、位置恢复、CacheOutTask 清理仅是待最终构建验证的当前补丁，绝不表示已推送。
