# 官方构建修复记录

- 黄昏仓库：https://github.com/vhj-214/Huanghun-TG
- 官方仓库：https://github.com/DrKLO/Telegram
- 官方最新提交（2026-12-01）：`378037ad3c81fe838d8e16fbf3af0b4b58e9f0df`，提交信息：`update to 13.4.0 (7371)`。
- 最近失败运行：https://github.com/vhj-214/Huanghun-TG/actions/runs/46786513288
- 最近失败提交：`491ff5ee9c9f808e8e430fdea7a58c43972b99d9`。
- 云端失败位置：`:TMessagesProj:compileStagingJavaWithJavac`，缺失 `SimpleActionBar`、`SimpleActionBarMenuOverlay`、`MenuOverlayHost`、`ItemOptions.ScrimOverlay`、`PrismaHighlightingService` / `PrismaHighlighter`，缺失 ZXing Writer/Aztec/Code128/PDF417，以及 `androidx.swiperefreshlayout.widget.CircularProgressDrawable`。
- 修复原则：采用官方 13.4.0 对应实现；保留黄昏自定义 `QRCodeWriter`，只补齐官方 ZXing 3.5.4 source 中缺失包；加入官方 `libprisma` 子模块、Prisma Java/JNI/CMake/grammars.dat；加入 swipe refresh 依赖；修复多占位符资源的 `formatted="false"`。
