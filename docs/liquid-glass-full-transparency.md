# 全站 iOS 液态水晶玻璃改造说明

## 一、目标

把整个客户端——不只是设置页，也包括主界面、聊天、弹窗、列表、标题栏、冷启动帧——统一成 iOS 液态水晶玻璃（Liquid Glass）外观：

- 表面全部半透明，壁纸透过玻璃可见；
- 深浅色主题都走玻璃路径，不再有"深色玻璃、浅色白板"的分裂；
- 不闪退、不出现黑边 / 黑底 / 白块 / 闪白。

## 二、为什么原来只有一部分页面是玻璃

改造前仓库里已经有一套完整的玻璃引擎（`org.telegram.ui.Components.blur3`），但被四处结构性限制卡住：

| 阻挡点 | 后果 |
| --- | --- |
| `Theme.getColor()` 对 `key_windowBackgroundWhite/Gray` 强制 `\|= 0xff000000`，而且默认主题分支会提前 `return`，连这句都绕不到 | 全仓 **411 处** `setBackgroundColor(getColor(key_windowBackgroundWhite/Gray))` 永远是实心白/灰，整页发白 |
| `BlurredBackgroundProviderBuilder.backdropAlpha` 默认 `1f` | 26 个 provider 里只有 2 个下调过，另外 21 个把模糊快照 + 乳白玻璃层 100% 盖在壁纸上 = 实心磨砂白板 |
| `BaseFragment.applySettingsGlassWallpaper()` 只认类名白名单 | 白名单之外的页面（个人资料、统计、机器人、社区等）完全不会玻璃化 |
| `values-v21/-v31/-night-v31/styles.xml` 的 `windowBackground` 写死白/黑，优先级高于 `values/` | API 21+（等于全部真机）冷启动第一帧永远是纯白或纯黑 |

本仓库历史文档 `glass-top-black-fix.md`、`login-glass-fix.md`、`chat-top-transparency.md` 记录的坑（标题栏变黑、白块闪烁、壁纸错位）都已在本轮改造中按同样思路规避。

## 三、核心设计：一个调参中心 + 一层永不黑底的兜底

### 3.1 `blur3/HuanghunLiquidGlass.java`（新增）

全站玻璃外观的**唯一**调参入口。所有表面都从这里取不透明度，不再各自硬编码 `0.85f / 0.76f`。

| 常量 | 值 | 含义 |
| --- | --- | --- |
| `BODY_LIGHT` / `BODY_DARK` | `0.10f` / `0.18f` | 玻璃体不透明度，壁纸几乎完全透出 |
| `TINT_LIGHT` / `TINT_DARK` | `0.08f` / `0.12f` | 液态乳白着色层 |
| `BACKDROP` | `0.55f` | 模糊层整体缩放，原来的实心磨砂就靠它降下来 |
| `FALLBACK_LIGHT` / `FALLBACK_DARK` | `0.34f` / `0.42f` | **没有模糊源时**的兜底，仍然半透明但保证可读 |
| `STROKE_TOP_*` / `STROKE_BOTTOM_*` | 见源码 | 折射高光描边 |

提供 `bodyColor / fallbackBodyColor / tintColor / surfaceColor / cardColor / scrimColor / soften` 七个取色方法。

### 3.2 `Components/HuanghunWindowBackgroundDrawable.java`（新增）

**这是"永不黑底"的结构性保证。**

窗口背景不再是空 Drawable，而是当前壁纸的快照。任何半透明表面透下去看到的都是壁纸；壁纸缺失 / 解码失败 / 内存不足时退回中性灰蓝渐变（不是纯黑也不是纯白）。

刻意不共享 `Theme.getCachedWallpaper()` 实例：那个 Drawable 只能有一个回调宿主，挂到窗口会和页面抢动画，表现就是壁纸跳动。这里只把它按窗口尺寸栅格化一次，绘制开销是一次 `drawBitmap`。

挂载点：`LaunchActivity.onCreate()`，销毁时 `release()` 释放位图与通知中心引用。

## 四、逐点改动

### 4.1 全局取色（影响面最大）

**`ActionBar/Theme.java`** — 在 `getColor(key, isDefault, ignoreAnimation)` 最前面拦截两类"底板" key：

```java
if ((key == key_windowBackgroundWhite || key == key_windowBackgroundGray)) {
    return multAlpha(base, dark ? 0.18f : 0.10f);   // 页面底：最透明档
}
if (key == key_dialogBackground) {
    return multAlpha(base, dark ? 0.82f : 0.72f);   // 弹窗/弹层/菜单：厚玻璃档
}
```

- 放在最前面是必须的：默认主题分支会 `return getDefaultColor(key)` 提前退出，末尾那句 `|= 0xff000000` 根本管不到；
- 只处理这三类 key。`key_actionBarDefault` 等保持不透明，标题栏的透明交给 ActionBar 自己的玻璃层，否则图标、选中态、分隔线会一起发灰；
- `key_dialogBackground` 是**第二大缺口**：全仓 **102 处**直接拿它铺底、**152 个文件**引用，是"弹窗永远是白板"的来源。这里用 0.72/0.82 的厚玻璃档而不是页面底那一档——面板里是密集文字和输入框，太透会糊在壁纸纹理上；
- 整段包在 `try/catch` 里，主题还没初始化时保持原行为；
- **注意双重衰减**：`AlertDialog` 与 `BottomSheet` 原本又会各乘一次透明度，叠加后会淡到看不清文字。这两处的二次压暗已移除，只保留 `blurOpacity` / `setAlpha` 做最终观感微调。
- 另外三个大面积白底也纳入了厚玻璃档（0.86 / 0.78）：`key_actionBarDefaultSubmenuBackground`（长按消息 / 右上角下拉菜单）、`key_chats_menuBackground`（侧边抽屉）、`key_chat_emojiPanelBackground`（表情贴纸面板）。

### 4.1.1 二次透明度衰减修正（重要）

把 `key_windowBackgroundWhite` 变成半透明后，**任何对它的 `multAlpha()` 都会再乘一次**。玻璃引擎里正好有 6 处这么写：

```java
.setLiquidGlassTintColor((r, isDark) -> Theme.multAlpha(
        Theme.getColor(Theme.key_windowBackgroundWhite, r), 0.12f))   // 0.12 × 0.12 = 0.014
```

主界面的标题、搜索行、文件夹标签、表情面板着色会被压到几乎归零，玻璃看起来像"没上色"。这 6 处（`mainNavigationTransparentGlass`、`mainChatRowGlass`、`mainSearchResultsGlass`、`chatEmojiPanelGlass`）已全部改为用**不透明白做基色**再乘 alpha：

```java
.setLiquidGlassTintColor((r, isDark) -> HuanghunLiquidGlass.tintColor(0xFFFFFFFF, isDark))
```

`scrimMenuBackground` 同理改为不透明基色。其余 42 处 `multAlpha(getColor(...))` 经逐个核对，取的是 `key_windowBackgroundWhiteBlackText / GrayText / BlueText / ValueText` 这类**文字与图标色键**，未受影响；真正涉及背景 key 的约 8 处（`RecyclerListView` 分组底板、搜索 fallback、导航色合成等）变透明正是预期效果。

### 4.2 玻璃材质默认值

**`blur3/drawable/color/BlurredBackgroundProviderBuilder.java`** — `backdropAlpha` 默认值从 `1f` 改为哨兵 `-1f`，`getBackdropAlpha()` 在液态玻璃开启时返回 `HuanghunLiquidGlass.BACKDROP (0.55f)`，关闭时仍是 `1f`。**一行改动影响 21 个 provider、89 个调用点。**

**`blur3/drawable/color/impl/BlurredBackgroundProviderImpl.java`** — 11 个原本 `0.85f/0.76f` 实心填充的表面降到水晶档：

`emojiViewButton`、`attachMenuSearch`、`bottomPanelChatActivity`、`attachMenuActionBar`、`bulletin`、`inputFieldShareAlert`、`premiumButton`、`scrimMenuBackground`、`chatEmojiPanelGlass`、`photoViewerMenu`、`searchFloatingDate`。

其中 `bottomPanelChatActivity` 原来在没有模糊源时 `setAlphaComponent(color, 255)` 直接返回实心，这就是某些设备上输入框是白板的原因，已改为走兜底玻璃。

顺手修了 `scrimMenuBackground` 里 `Theme.getColor(key)` 漏传 `resourcesProvider` 的 bug。

### 4.3 页面级玻璃化

**`ActionBar/BaseFragment.java`**

- 玻璃化条件从"类名白名单"扩展为「白名单 **或** 液态玻璃开启且页面还没有自己的底」；
- `needsLiquidGlassSurface()`：透明底 → 需要壁纸；白底/灰底 → 需要壁纸；自绘背景（聊天、相册、画布）→ 不碰；
- 新增 `actionBar.hasOwnGlassSurface()` 排除：已经有自己玻璃标题栏的页面（聊天、主界面、话题、统计）不再重复铺壁纸，避免标题栏错位和滚动闪烁；
- `clearOpaqueSettingsFills()` 的白底判断改为 **RGB 比较**——主题 key 现在是半透明，View 上残留的是旧的不透明纯色，比 ARGB 永远不相等，白底会清不掉；

**`ActionBar/ActionBar.java`** — 新增 `hasOwnGlassSurface()`，暴露 `blurredBackground || glassDrawable != null`。

**`ActionBar/ActionBarLayout.java`** — 6 处 `fragmentView.setBackgroundColor(getColor(key_windowBackgroundWhite))` 改为 `Color.TRANSPARENT`；侧滑返回露出的那条白边也改为透明。现在透出的是窗口壁纸兜底层。

### 4.4 弹窗

**`ActionBar/AlertDialog.java`** — 原本 `blurredBackground` 只在深色主题启用，浅色就是实心白板（`blurOpacity` 甚至到 `0.985`）。现在：

- 液态玻璃开启时，深浅色都走玻璃路径；
- 底板改用 `HuanghunLiquidGlass.bodyColor()`；
- `blurOpacity` 深色 `0.62` / 浅色 `0.50`。

### 4.5 冷启动第一帧

`values/styles.xml`、`values-v21/styles.xml`、`values-v31/styles.xml`、`values-night/styles.xml`、`values-night-v31/styles.xml` 共 **12 处** `windowBackground` 从 `@android:color/white` / `@android:color/black` / `#1f2732` / `#222222` 改为新增的：

- `drawable/huanghun_window_bg_light.xml` — 柔和浅灰蓝渐变
- `drawable/huanghun_window_bg_dark.xml` — 极深中性灰蓝渐变

**限定符目录必须一起改**：`values-v21` / `values-v31` / `values-night-v31` 的优先级高于 `values/`，只改 `values/` 等于没改——这是"闪白 / 闪黑边"最常见的残留原因。

### 4.6 系统栏与底部弹层

**`LaunchActivity.setNavigationBarColor(int)`** — 该项目的导航栏是自绘的（`drawerLayoutContainer.internalNavbarPaint`），原来会画一条不透明的主题白/灰条。液态玻璃开启时改为传 `Color.TRANSPARENT`，直接透出窗口壁纸兜底层。

图标明暗**不受影响**：`setLightNavigationBar` 用的 `mode` / `brightness` 是在 `setNavigationBarColor` 之外、用原始颜色算好的，所以透明底不会出现白图标压在浅色壁纸上的情况。状态栏原本就是 `setStatusBarColor(0)`，保持透明。

**`ActionBar/BottomSheet.java`** — 底部弹层（选择器、更多菜单、各种设置子面板）底板从实心白/黑降到玻璃档。

这里刻意**不改颜色、只降整体 alpha**（`shadowDrawable.setAlpha(160)`）：底板是 `PorterDuff.Mode.MULTIPLY` 着色，直接传半透明色会让底板颜色失真发紫。

### 4.7 折射 / 高光参数中心

`blur3/HuanghunLiquidGlass.java` 新增 6 个 AGSL 着色器参数，原来硬编码在 `BlurredBackgroundDrawableRenderNode.update()` 调用处：

| 常量 | 值 | 作用 |
| --- | --- | --- |
| `SPECULAR` | `1.55f` | 边缘镜面高光，iOS 液态玻璃最明显的特征 |
| `DISPERSION` | `1.05f` | 边缘色散（彩虹边） |
| `FROST` | `0.30f` | 磨砂体厚度，越低越通透 |
| `FRESNEL` | `1.35f` | 菲涅尔边缘反射，负责"厚度感" |
| `REFLECTION` | `1.25f` | 环境反射 |
| `GRAIN` | `0.10f` | 微表面颗粒，防止大面积玻璃发假 |

现在改"水晶感"只需要动这一处。

### 4.8 自家页面

- `com/Huanghun/protocol/ProtocolLoginHelper.java` — 指标卡片、详情面板的浅色硬编码 `Color.rgb(247,249,253)` / `Color.rgb(241,245,252)` 改为 `HuanghunLiquidGlass.cardColor()`；深灰文字改为主题文字 key（深色主题下不再糊在黑底里）。
- `com/Huanghun/ContactAuthorActivity.java` — 写死的深黑绿底 `Color.rgb(23,24,22)` 改为透明，WebView 自身底色也设为透明。
- `Components/ThemeEditorView.java` — 3 处 `0xffffffff` 白底改为主题根背景（已玻璃化）。

## 五、防闪退 / 防黑底设计

| 风险 | 处理 |
| --- | --- |
| 主题未初始化时取色 NPE | `Theme.getColor` 拦截段整体 `try/catch`，异常回落原逻辑 |
| 无限递归（`isCurrentThemeDark` 回调 `getColor`） | 已核对：`isCurrentThemeDark()` 只读 `currentTheme.isDark()`，不会递归 |
| 壁纸还没加载好 → 黑底 | 窗口兜底 Drawable 从第一帧就存在，画壁纸快照，取不到就画渐变 |
| 模糊源不可用（低端机 / 关闭模糊 / 正在重建） | `surfaceColor()` 自动切到 `fallbackBodyColor()`，半透明但可读，不会白字压壁纸 |
| 位图内存 | 窗口快照单张、尺寸变化才重建、销毁时 `recycle()`；异常路径全部 `try/catch` |
| 壁纸动画抢占 | 窗口层只用位图快照，不注册 `MotionBackgroundDrawable` 回调 |
| 重复铺壁纸导致闪烁 | `hasOwnGlassSurface()` 排除已有玻璃层页面；自绘背景页面不参与 |
| 白底清不掉 | `clearOpaqueSettingsFills` 改为 RGB 比较 |

**回退开关**：全部行为受 `LiteMode.FLAG_LIQUID_GLASS` 控制（设置里的液态玻璃开关）。关掉后回到改造前的白名单行为，只有窗口渐变背景和"永不黑底"的兜底层保留（这两项本身无害）。

## 六、调参指南

| 想要的效果 | 改哪里 |
| --- | --- |
| 壁纸更明显 / 玻璃更实 | `HuanghunLiquidGlass.BODY_LIGHT / BODY_DARK / BACKDROP` |
| 模糊质感强弱 | `HuanghunLiquidGlass.BACKDROP`（0.35 更透，0.75 更实） |
| 边缘折射高光强弱 | `STROKE_TOP_LIGHT / STROKE_BOTTOM_LIGHT`，或单个 provider 的 `setStrokeColorTop/Bottom` |
| 某个表面单独调 | `BlurredBackgroundProviderImpl` 里对应方法，或调用点 `.setBackdropAlpha(x)` |
| 弹窗透明度 | `AlertDialog` 构造里的 `blurOpacity` 赋值 |
| 冷启动底色 | `res/drawable/huanghun_window_bg_light.xml` / `_dark.xml` |

## 七、验证情况与边界

**已完成**

- 15 个改动 / 新增 Java 文件逐个通过 `javalang` 解析（15/15）；
- 改动文件数：20（15 Java + 5 XML），新增 2 个 Java 类、2 个 drawable、1 份文档；
- 全仓 3266 个 Java 文件做了一次完整 `javalang` 解析：84 个报错全部是**未修改的原始文件**（`DialogsActivity`、`ChatActivity`、`PhotoViewer`、`MessageObject` 等），是 javalang 对 Java 21+ 语法（模式匹配、switch 表达式等）的固有局限，与本次改动无关；本次改动的 15 个文件全部落在这 84 个之外；
- 5 个改动的 XML（含 4 个限定符目录）通过 `ElementTree` 解析校验；
- 接口签名逐个核对：`NotificationCenterDelegate.didReceivedNotification(int,int,Object...)`、`Theme.multAlpha`、`Theme.isCurrentThemeDark`、`Theme.getCachedWallpaperNonBlocking`、`AndroidUtilities.runOnUIThread`、`ActionBar.hasOwnGlassSurface`、5 个主题 key 常量；
- 递归风险专项核对：`Theme.getColor` 里调用的 `isCurrentThemeDark()` 只读 `currentTheme.isDark()`，不会回环到 `getColor`。

**边界**

本机没有 Android SDK / NDK（JDK 17，项目需要 21），`/user` 剩余约 950 MB，跑不了 `gradlew`，也构建不了 APK、做不了真机 / 模拟器 UI 验证。语法与引用校验不等于可运行，最终外观与稳定性需要在有 SDK 的机器或 GitHub Actions 上跑一次完整构建确认：

```bash
./gradlew :TMessagesProj:compileStagingJavaWithJavac -PnativeTarget=SKIP
```

`nativeTarget=SKIP` 只做 Java/Kotlin 编译检查，不构建原生库，也不能用这种方式产出可安装包。

**已有的一道保险**：`BlurredBackgroundDrawableRenderNode.disableLiquidGlassEffect()` 在 AGSL shader 构造或执行失败时会自动把 `FLAG_LIQUID_GLASS` 关掉并回落到跨版本半透明绘制。所以即使某台设备的 GPU 不支持这个 shader，也是"回到普通玻璃"，不会崩、不会黑屏。

## 八、建议回归清单

1. **冷启动**：浅色 / 深色 / 跟随系统，确认第一帧不是纯白或纯黑。
2. **主界面**：聊天列表滚动、新建消息动画、搜索、文件夹切换、下拉刷新；标题栏不应重复绘制或闪烁。
3. **聊天页**：联系人 / 群组 / 频道 / 话题分别看顶部胶囊与顶部面板；输入框、表情面板、附件面板、长按菜单。
4. **设置全链路**：从"设置"逐页进到聊天设置、贴纸与表情、隐私与安全、通知、数据与存储、聊天文件夹、设备、省电，每页滚动到底再返回。
5. **弹窗**：AlertDialog 确认框、分享面板、选择器、底部弹层，深浅色各一次。
6. **自家页面**：黄昏服务、本机详情、协议登录、协议构建、联系作者。
7. **转场**：侧滑返回中途截停、连续前进后退，确认不再露白边。
8. **关闭液态玻璃开关**后重复 1–7，确认回到原行为且不崩。
9. **低端路径**：关闭聊天模糊后重复 2–5，确认兜底玻璃可读、不黑底。
10. **主题切换**：停留在设置页 / 聊天页切主题、换壁纸，确认页面背景不被刷回白/黑。
