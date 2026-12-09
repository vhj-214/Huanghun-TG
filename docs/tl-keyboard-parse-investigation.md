# TL_keyboardButtonRow 解析排查记录

日期：2026-12-10

## 用户现象

启动四合一构建后弹窗：`can't parse magic 0 in org.telegram.tgnet.TLRPC$TL_keyboardButtonRow. Source: NETWORK`。这不是 ABI 或具体手机型号错误，而是网络 TL 数据在回复键盘的行对象处解析错位。

## 外部对照

官方实现将新键盘行定义为 `TL_keyboard.TL_keyboardInlineButtonRow`，构造器 `0x19420AF6`；历史 layer 228 行定义为 `TL_keyboardInlineButtonRow_layer228`，构造器 `0x77608b83`。layer 228 的按钮通过 `TL_keyboard::TLdeserializeLegacy` 解析，再转换为兼容对象。官方 `TL_replyKeyboardMarkup` 使用 `ArrayList<TL_keyboard.KeyboardButtonRow>`，而不是把所有行直接声明成旧版 `TLRPC.TL_keyboardButtonRow`。[1]

## 当前分支关键实现

`TMessagesProj/src/main/java/org/telegram/tgnet/TLRPC.java`：

- `ReplyMarkup` 添加了本地字段 `ArrayList<TL_keyboardButtonRow> rows`。
- `TL_replyKeyboardMarkup`、`TL_replyInlineMarkup` 等都直接使用 `Vector.deserialize(stream, TL_keyboardButtonRow::TLdeserialize, exception)`。
- `TL_keyboardButtonRow.TLdeserialize` 同时接受旧构造器 `0x77608b83` 和新构造器 `TL_keyboard.TL_keyboardInlineButtonRow.constructor`，但无论构造器类型都实例化旧的 `TLRPC.TL_keyboardButtonRow`。
- 旧行的 `readParams` 用 `KeyboardButton::TLdeserialize` 直接解析按钮。

`TMessagesProj/src/main/java/org/telegram/tgnet/LegacyKeyboardCompat.java` 只处理序列化和单个旧按钮读取，没有把官方 `TL_keyboard.KeyboardButtonRow` / `KeyboardInlineButton` 做完整的网络反序列化桥接。

## 初步结论

四合一只决定 ABI 打包，不会改变 TL 构造器。弹窗来自协议层兼容改造：当前分支把官方新/旧键盘行混合映射到旧类，遇到某类网络回复键盘时读取位置错位，后续 4 字节被读成行构造器 `0`，因此出现 magic 0。当前修复改为完整消费现代 inline 按钮，并保留协议对象用于序列化。

## References

[1]: https://github.com/TelegramMessenger/Telegram-Android "Telegram Android 官方源码仓库"
