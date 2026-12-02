# 官方构建修复记录

- 黄昏仓库：https://github.com/vhj-214/Huanghun-TG
- 官方仓库：https://github.com/DrKLO/Telegram
- 官方最新提交（2026-12-01）：`378037ad3c81fe838d8e16fbf3af0b4b58e9f0df`，提交信息：`update to 13.4.0 (7371)`。
- 最近失败运行：https://github.com/vhj-214/Huanghun-TG/actions/runs/46786513288
- 最近失败提交：`491ff5ee9c9f808e8e430fdea7a58c43972b99d9`。
- 云端失败位置：`:TMessagesProj:compileStagingJavaWithJavac`，缺失 `SimpleActionBar`、`SimpleActionBarMenuOverlay`、`MenuOverlayHost`、`ItemOptions.ScrimOverlay`、`PrismaHighlightingService` / `PrismaHighlighter`，缺失 ZXing Writer/Aztec/Code128/PDF417，以及 `androidx.swiperefreshlayout.widget.CircularProgressDrawable`。
- 修复原则：采用官方 13.4.0 对应实现；保留黄昏自定义 `QRCodeWriter`，只补齐官方 ZXing 3.5.4 source 中缺失包；加入官方 `libprisma` 子模块、Prisma Java/JNI/CMake/grammars.dat；加入 swipe refresh 依赖；修复多占位符资源的 `formatted="false"`。

## 2026-12-02 Prisma C++17 修复

- 失败运行：https://github.com/vhj-214/Huanghun-TG/actions/runs/46848589069
- 失败位置：`prisma/source/SyntaxHighlighter.cpp`（`constexpr std::string_view`）与 `LanguageTree.cpp`（`std::lock_guard` CTAD）。
- 根因：Nagram JNI 顶层把 `CMAKE_CXX_FLAGS` 固定为 `-std=c++14`，覆盖了 Prisma 目标的 `cxx_std_17`；官方 13.4.0 的 Prisma 源码要求 C++17。
- 修复：为 Prisma 静态库显式设置 `CXX_STANDARD 17` 并追加 `-std=c++17`；为 `PrismaEngine.cpp` / `PrismaJni.cpp` 桥接源文件补齐官方使用的 `-std=c++17 -fexceptions -frtti` 与 `BOOST_REGEX_STANDALONE`。
- 本地验证：`./gradlew :TMessagesProj:assembleStaging -PnativeTarget=arm64-v8a` 构建成功，产物为 `Huanghun-v16.2-1263-arm64-v8a.apk`，包名 `com.Huanghun`，签名证书 SHA-256 与工作流一致，`libtmessages.49.so` 已导出 `PrismaHighlighter` 的 JNI 符号。
