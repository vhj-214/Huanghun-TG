# 官方 Telegram Android 12.9.2 → 13.2.2 更新分析与移植路线

> 分析对象：https://github.com/TelegramMessenger/Telegram-Android
> 基线：黄昏当前代码对应官方 `12.9.2 (6991)`（2026-08-02，提交 `b7561f0c64`）
> 目标：官方最新 `13.2.2 (7303)`（2026-11-12，提交 `21f7d109da`）
> 对比方式：两版本源码树逐文件比对（`TMessagesProj/src/main/java`、`res/values/strings.xml`）

## 一、结论先行

1. 官方在这 3 个月里做了一次**大重构**，不是若干个独立小功能：
   - 新增 `org/telegram/utils/glass`（17 个类，被 **98 个文件**引用）——官方自己也做了「液态玻璃」渲染引擎；
   - 新增 `org/telegram/utils/settings`（7 个类，18 个文件引用）——设置项框架重写；
   - 新增 `org/telegram/utils/twidget`（20 个类，33 个文件引用）——聊天内 HTML 组件引擎（QuickJS 沙箱 + 原生）；
   - 新增 `org/telegram/ui/Wallet`（48 个类）——TON 钱包 / Walt / GRAM。
2. 因此**不能整包合并**：官方 glass 引擎会和黄昏自研的液态玻璃改造正面冲突，设置框架与 `SharedConfig` 代理结构也已被重写，整包合并等于把黄昏已有功能全部推倒重来，与「不改动已有功能」的要求相反。
3. 可行做法是**按功能逐个增量移植**，并且只挑不依赖官方新框架的部分。本文末尾给出优先级清单。

## 二、版本时间线与功能

| 版本 | 日期 | 主要内容 |
| --- | --- | --- |
| 12.10.0 | 2026-08-25 | 十三周年更新：群组/频道**欢迎消息**、消息内**交互按钮**、**内联文档**（文档/音乐直接在消息里预览）、**签名礼物**、应用更新占位符、更丰富的文本编辑 |
| 12.10.1–12.10.6 | 2026-08-25 → 09-30 | 修复与小改进 |
| 13.0.0 | 2026-10-13 | 内置 **Web 代理**支持；Wallet 改名 **Walt** 并改为小程序入口；AI 机器人**暂停生成**；小程序举报入口；Android 视频消息提升到 480×480@30fps |
| 13.1.0 | 2026-10-20 | **礼物 2.0**（隐藏/移除常驻礼物、NFT 礼物转入 TON 链）；**GRAM 钱包卡片**可展示在个人资料；**二维码个性化**（表情、礼物）；免费私信链接 |
| 13.2.0 | 2026-11-05 | 聊天内**交互式 HTML 组件**（HTMLBubbles / Twidget，32KB 限制、600×600）；**Sidebar** 话题布局；电子票券/登机牌；标签页头部改版 |

## 三、代码级变化地图

`TMessagesProj/src/main/java` 下（已排除随仓库内置的 google/zxing 第三方代码）：

- Java 文件：基线 3021 → 新版 2292（减少部分是第三方库改为 submodule）
- **新增 Java 文件 247 个**，其中核心新增：
  - `org/telegram/ui/Wallet/*` 48 个（钱包）
  - `org/telegram/ui/QrShare/*` 15 个，约 13,570 行（二维码分享）
  - `org/telegram/utils/glass/*` 17 个（玻璃引擎）
  - `org/telegram/utils/twidget/*` 20 个（组件引擎）
  - `org/telegram/utils/pip/*` 11 个 + `Components/voip/*Pip*`（画中画）
  - `org/telegram/utils/recorder/*` 19 个（录音/圆形视频录制重写）
  - `org/telegram/utils/proxy/*` 3 个，1,757 行（Web 代理）
  - `org/telegram/utils/code/highlight/*` 4 个（代码高亮，依赖原生 Prisma）
  - `org/telegram/utils/settings/*` 7 个（设置框架）
  - `org/telegram/tgnet/tl/TL_wallet / TL_toncenter / TL_ephemeral / TL_keyboard`
- 字符串：`values/strings.xml` 新增 **515 个 key**，其中 `Wallet*` 255 个、`Gift*` 35 个、`Qr*` 33 个、`Push*` 28 个、`Round*` 14 个、`Rich*` 13 个，其余为欢迎消息、社区、机器人管理等。

## 四、为什么不能整体合并（具体冲突点）

1. **玻璃渲染**：官方 13.x 的 UI 大面积改为 `utils/glass` 的 `GlassEngine`/`GlassDrawable`，共 98 个文件引用；黄昏的液态玻璃是另一套实现（`huanghun-liquid-glass` 改造包 + 自定义 `BaseFragment` 绘制）。两者只能二选一，整包合并会直接覆盖黄昏现有观感。
2. **设置框架**：官方新增 `BooleanSetting/EnumSetting/SettingsPreferences` 等，`SharedConfig` 大量设置项迁移；黄昏的设置页、代理页、协议功能都直接读写 `SharedConfig`，迁移会牵连全部自定义功能。
3. **代理模型**：官方把 `SharedConfig.ProxyInfo`（address/port/username/password/secret）改为包裹 `ProxySettings` 对象并新增 `Type.WEB`，`proxy_list` 序列化格式随之改变。黄昏刚加入的「机场订阅」正是基于旧结构，直接替换会让订阅节点指纹与列表失效。
4. **TL 层**：13.x 拆出 `TL_wallet`、`TL_keyboard`、`TL_ephemeral` 等，`TLRPC` 结构变动；原生 `tgnet` 也随之更新，二进制接口需要与 Java 侧严格匹配。
5. **原生库**：代码高亮（PrismaJni + grammars.dat）、组件引擎（QuickJS）、录制器 v2 都需要重新编译 native，且与官方 `jni` 子模块版本绑定。

## 五、可分阶段移植清单（按风险/收益排序）

| 优先级 | 功能 | 来源版本 | 依赖 | 风险 | 说明 |
| --- | --- | --- | --- | --- | --- |
| P0 | **Web 代理（`tg://webproxy`）** | 13.0 | 纯 Java + `androidx.webkit` | 中 | `WebProxyTransport` 在本机起监听端口，native 仍按普通 MTProto 代理连 `127.0.0.1:port`，不需要改 C++；只需给 `ProxyInfo` 增加类型字段并在 `ConnectionsManager` 两处挂钩 |
| P1 | 代码块高亮 | 13.x | 原生 Prisma + `grammars.dat` | 中高 | 需同步官方 jni 源与资源，再改 `ChatMessageCell` 绘制 |
| P1 | 二维码分享升级 | 13.1 | 官方 glass（需裁剪） | 中高 | 黄昏已有 `QRCodeBottomSheet`，可只借鉴「个性化二维码」的绘制逻辑，不引入 glass |
| P2 | 系统画中画（PiP） | 13.x | `utils/pip` + 通话/视频页改造 | 中高 | 独立模块，但要改 `LaunchActivity` 与视频播放器 |
| P2 | 录音/圆形视频 v2 | 13.x | 原生 `AudioRecorderNative` | 高 | 需重新编译 native 并替换现有录制链路 |
| P3 | Wallet / Walt / GRAM | 13.0–13.1 | TL_wallet、TON 库、服务端开关 | 极高 | 48 个类 + 255 条文案，且依赖官方设置框架 |
| P3 | 聊天内 HTML 组件 | 13.2 | QuickJS 原生 + 沙箱 | 极高 | 需引入 `twidget` 子模块与原生引擎 |
| P3 | 欢迎消息 / 社区 / 礼物 2.0 | 12.10–13.1 | 新 TL + 大量 UI | 高 | 依赖服务端 layer 与官方 UI 框架 |

## 六、建议的落地方式

1. 每个功能单独开分支（如 `feat/webproxy`），只做**新增文件 + 少量挂钩**，不改动黄昏已有页面结构。
2. 先在 `arm64-v8a` 单 ABI 上跑一次构建验证（约 15–20 分钟），通过后再合并到 `dev` 出 universal 包。
3. 每个功能都要在真机上验证：原有液态玻璃观感、协议导入、机场订阅、Passkey 等功能不受影响。

> 本文只做分析与规划，未改动任何现有功能代码。
