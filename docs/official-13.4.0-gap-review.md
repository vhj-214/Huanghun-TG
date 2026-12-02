# Huanghun-TG 与官方 Telegram 13.4.0 差异审查

审查基线：官方 `DrKLO/Telegram`，HEAD `378037ad3c81fe838d8e16fbf3af0b4b58e9f0df`（2026-12-01，13.4.0 / 7371）；黄昏客户端审查时为 `dev` 分支 `0c3ca35fa36b9d40481bf76d1b2247ee84286b24`（客户端版本名 16.2）。本报告记录可从源码调用路径确认的行为差异和重点候选，不把两套代码的行数、重排或版本号差异当成功能优劣。此大型 Android 客户端审查按功能域抽查核心实现，不代表对每个 UI、API 和所有历史提交逐行证明。

## 核心结论

黄昏已有一组应明确保留的功能：定制消息气泡、液态玻璃对话列表效果、桌面宠物、按屏蔽对象过滤群组反应、通话虚拟摄像头与本地隐私聊天文件夹、自动下载过滤规则、IPv6 代理支持、UnifiedPush 推送及其黄昏 APK 发布/签名配置。这些不是上游通用实现的替代品，未来同步官方代码应按方法和调用点合并，不能整文件覆盖。

本次确认的黄昏不足/上游实现更完整处包括：实时位置共享的后台服务恢复与过期清理；图片缓存队列结束后的中断状态清理；黄昏原本将 Passkey 支持额外限制为 Android 14+；黄昏已有 JPEG/XMP 动态照片识别但缺少官方的 HEIF 容器识别；此外还有故事媒体下载节流和 RTMP 群直播/听众会话等缺口。第一轮审查曾错误地将 Passkey 整体判作缺失，已根据黄昏实际登录、凭证管理、控制器和 TL 调用链更正。本报告后续以本地源码复核为准。

## 按功能域对照

| 功能域 | 黄昏需保留 | 官方 13.4.0 的不足补齐方向 / 黄昏缺口 | 建议 |
|---|---|---|---|
| 界面、主题与导航 | `ChatMessageCell.getHuanghunBubbleDrawable()`、`Theme` 中 005 气泡布局；`DialogCell.setHuanghunLiquidGlass()`；`LaunchActivity` 接入的 `HuanghunPetOverlay` | 官方新增 `Components/TopicsSidePanel.java`，含话题侧栏、搜索、筛选和创建入口；依赖论坛/保存消息控制器与聊天宿主布局 | 保留所有黄昏绘制分支。TopicsSidePanel 属完整功能开发，不作为本次低风险补丁；禁止替换整份 Theme 或 ChatMessageCell。 |
| 消息、群组与反应 | `tw/nekomimi/nekogram/filters/ReactionFilter.java` 对被屏蔽的群组成员/频道反应进行 UI 过滤，并覆盖气泡、反应者列表、未读提示等路径 | 未在该域确认值得直接反向移植的官方消息功能。服务器聚合反应数在缺少 `recent_reactions` 明细时无法精确归因 | 保留过滤器所有调用点；它是本地展示过滤，不是服务器端屏蔽。改动需回归 chosen reaction、未读已读状态及缺失明细。 |
| 媒体与下载 | 黄昏通话虚拟摄像头、自动下载过滤；黄昏已有 JPEG/XMP 动态照片解析与合成发送 | 官方额外支持 HEIF/HEIC 动态照片容器；故事媒体下载速率估算/请求节流；视频流预热；RTMP 播放器 | 本轮已适配 HEIF 识别并保留原 JPEG/XMP 路径；下载调度需检查黄昏队列/取消语义；RTMP 播放牵涉控制器、网络、VoIP 与 surface 生命周期。 |
| 通话 | `HuanghunVirtualCameraCapturer`、账号隔离的视频库、通话播放/暂停切换、默认摄像头/视频声音设置 | 上游 `VoIPService` 有较完整的通话前信令缓存/实例准备后重放；官方还支持 RTMP 群直播/大型广播听众及额外远端视频 sink | 信令缓存可作为可靠性专项复核；广播/RTMP 需整套协议与服务端兼容，不直接覆盖黄昏 VoIPService。 |
| 隐私与账号 | `HuanghunPrivacyFolderHelper`、本地聊天访问锁、延迟重置；黄昏已有 Passkey 控制器、登录流程、凭证管理页及 TL API | 黄昏原将 `BuildVars.SUPPORTS_PASSKEYS` 限制为 API 34+，而登录/系统 API 本身已有 API 28+ 检查；官方功能开关为 true | 本轮将能力开关与官方对齐为 true，由现有 API 28+ 入口检查平台支持。需在 Android 9+ 设备回归可用/不可用 Credential Manager 和原验证码登录。黄昏本地访问锁只是客户端访问门槛，不应宣称为数据库加密或服务端安全机制；一次 SHA-256 口令派生也不宜作强安全边界。 |
| 网络、缓存与数据库 | `DownloadController` 的自动下载过滤；`ConnectionSocket.cpp` 中 IPv6 代理地址/解析处理 | 上游有跨 Java/JNI/C++ 的下载字节预算、图片缓存任务结束后的线程清理、视频流预热、数据库 REAL 文本精度兼容设置 | 线程清理已纳入本轮；下载字节预算和视频预热需完整调用链。黄昏 SQLite 为 3.39.3，上游配置针对 SQLite 3.54.1，本轮未照搬 `SQLITE_DBCONFIG_FP_DIGITS`。 |
| Android 生命周期与发布 | 黄昏前台推送通知选项、定位自定义变换、Manifest 权限/配置、APK Application 与签名发布链 | 官方实时位置服务有应用恢复后的重启入口、服务失败提示以及过期共享停止定位的收尾；黄昏删去了部分恢复和清理分支 | 本轮恢复前台重启及过期收尾，同时保留 `NekoLocation.transform()`、服务实现和现有通知。Manifest 全文件访问等敏感权限需按黄昏实际用途审查，不应盲目删改。 |
| 系统推送与集成 | 黄昏端到端 UnifiedPush 分发器注册、解密/回退唤醒、推送路由及 connector 依赖 | 官方采用 Firebase/Huawei 推送，不等价于 UnifiedPush 替代方案 | 保留 UnifiedPush 全链路；配置默认网关、凭证轮换、注销和密钥日志应另做安全审计。 |

## 本轮实施

1. 在 `LocationController` 中恢复官方的共享位置过期收尾：最后一个共享过期后调用 `stop(true)`；`onAppResumed()` 在应用恢复前台时重启仍有效共享的位置服务，并在 `LaunchActivity.onResume()` 接入；`stopService()` 仅在所有账号均无活动共享时停止服务，保护多账号场景。未覆盖黄昏 `NekoLocation.transform()` 及自定义定位行为。
2. 在 `ImageLoader.CacheOutTask` 为实际解码任务添加 `try/finally`，清空已结束任务的 `runningThread` 引用并清理线程中断标志。线程池队列被多任务共享时，这可避免旧任务后续 `cancel()` 误中断新任务。
3. 移植官方 `HeifMotionPhoto` 解析器，并适配黄昏当前 ExoPlayer XMP 解析包名；`MediaController.PhotoEntry.isLivePhoto()` 优先识别 HEIF/HEIC，非 ISOBMFF 文件仍走既有 JPEG/XMP 路径。
4. 黄昏已有 Passkey 登录与凭证管理实现；本轮将 `BuildVars.SUPPORTS_PASSKEYS` 从 Android 14+ 门控改为 true，与官方对齐，实际登录入口仍使用现有 Android 9+ 系统版本检查。
5. 未移植官方 SQLite 精度设置：官方 vendored SQLite 版本为 3.54.1；黄昏 vendored SQLite 为 3.39.3，所需 `SQLITE_DBCONFIG_FP_DIGITS` 常量在黄昏头文件中不存在。直接套用会编译失败或引入不匹配的 native API。

## 后续高价值候选（未在本轮直接移植）

- 下载字节预算：同步 Java、JNI 和 native Request/ConnectionsManager 的字段与调度规则，不能只复制 C++ helper。
- 故事下载调度/视频流预热：依赖 FileLoadOperation、下载优先级和播放 operation 生命周期，需单独验证取消和并发。
- 私聊信令缓存：回移有界缓冲、实例 attach/detach 与清理；必须避免锁内 native 重入，并测试并发创建/挂断/转交。
- RTMP 群直播：涉及广播状态、播放器和多个 VoIP/network/surface 类；需有实际后端与群通话回归环境后再做。
- TopicsSidePanel：作为话题系统端到端功能开发，确认 TL/schema、Saved Messages 与窄屏/RTL 布局后实施。

## 验证范围

本轮构建验证以 `./gradlew :TMessagesProj:assembleStaging -PnativeTarget=arm64-v8a` 为准。运行时专项仍建议在 Android 设备上验证：位置权限撤销、进程被杀后恢复、多账号共享和过期停止；图片任务运行中取消、完成后取消、异常退出及下一个队列任务正常运行。
