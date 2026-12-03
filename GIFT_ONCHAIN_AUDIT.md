# 礼物购买路径源码对照与本地模拟方案

## 对照范围

- 黄昏工作树：`/home/ubuntu/Huanghun-chat`，工作分支 `manus/official-chat-widget`；其中保留了前序 Widget 聊天迁移改动。
- 黄昏原始克隆：`/home/ubuntu/Huanghun-TG`。
- 官方对照仓库：[`DrKLO/Telegram`](https://github.com/DrKLO/Telegram)，本地副本 `/home/ubuntu/Telegram-official`。此前比对针对 Telegram Layer 236 源码。

## 官方链上购买与黄昏原路径的差异

1. 官方 `TL_stars.TL_starGiftUnique` 增加了链上/固定价出售状态及价格字段，包括 `onchain_sale`、`fixed_sale`、`my_sale`、`offer_min_amount`、`fee_bps`；转售金额保存在 `resell_amount` 中。
2. 官方链上礼物购买不是普通本地扣款：需先向 Telegram 请求出售/交易信息，再通过 Gram 钱包签名、发送交易并同步交易结果。黄昏本地余额不能替代 TON 交易。
3. 普通 resale 的官方购买路径也使用 payment form 和 `sendStarsForm`；仅在客户端本地加一张礼物卡并不能改变服务器或 TON 所有权。
4. 官方协议更新还包括 `TL_inputInvoiceStarGiftResale` 的新构造器与参数。它只在真实服务器付款流程中需要，不能用于本地模拟购买的成功依据。

## 最终产品决策

用户最终明确选择：**所有礼物均使用黄昏客户端自定义本地余额模拟购买，不产生 TON 链上交易；链上/转售礼物购买成功后，本机修改礼物归属。**此选择覆盖此前讨论过的真实链上购买方案。

因此客户端不得调用礼物的链上买入、签名、发送或 Telegram payment-form 支付流程来完成这些购买，也不得把本地模拟结果描述成真实链上或服务器已转移。成功提示明确为“本地模拟购买成功”，并说明服务器/TON 所有权未改变。

## 当前实现位置

- 普通礼物：`TMessagesProj/src/main/java/org/telegram/ui/Gifts/SendGiftSheet.java` 将计算出的本地价格传给 `StarsController.buyStarGift(...)`；本地分支直接通过 `LocalStarsHelper` 扣款，保存本地礼物记录并返回，不请求 payment form。
- 礼物详情/转售购买：`TMessagesProj/src/main/java/org/telegram/ui/Stars/StarGiftSheet.java` 直接使用礼物对象携带的 `getResellAmount(currency)` 本地价格；根据本地 Stars 或 Gram 余额扣款，不再为价格请求转售 payment form。
- 市场转售购买：`TMessagesProj/src/main/java/org/telegram/ui/Gifts/ResaleGiftsFragment.java` 同样使用本地标价和本地余额；完成后从当前本机市场列表移除并刷新。列表再次从服务器加载时，会排除本机保存为已拥有的收藏礼物。
- Peer Color 中选择 resale 礼物的入口：`TMessagesProj/src/main/java/org/telegram/ui/PeerColorActivity.java` 也已统一到同一本地购买路径。
- 本地归属数据：`TMessagesProj/src/main/kotlin/xyz/nextalone/nagram/helper/LocalProfileGiftHelper.kt` 的 `transferLocalOwnership(...)` 更新本地礼物对象 owner、清除本地出售状态、保存到接收者本地礼物列表并通知资料页刷新；这些变化只保存在黄昏本机偏好/缓存中。

## 边界与验证说明

- 本地余额不足或缺少有效本地价格时，不扣款、不改本地归属。
- 所有本地成功提示均明确说明：“仅本机记录；Telegram 服务器和 TON 链所有权未改变。”
- TON 本地余额按当前 helper 存储的整数 Gram 折算；Nano TON 价格按需向上取整为本地 Gram 单位。
- 该方案不提供跨设备同步，也不对链上礼物原 owner、Telegram 市场或链上资产作实际变更声明。
- `StarsController.getResellingGiftForm()` 和 `buyResellingGift()` 中的旧服务器付款入口已标记废弃并禁用；当前 UI 没有调用点，前者不发起请求，后者只返回 `LOCAL_PURCHASE_ONLY`。
- 当前沙盒缺少 Android SDK（`ANDROID_HOME`、`ANDROID_SDK_ROOT` 均未设置）；Gradle 在配置阶段报 SDK location not found，因此 APK/设备构建验证未完成。静态搜索检查与 `git diff --check` 已通过。

## 官方源码定位

- 官方协议：`TMessagesProj/src/main/java/org/telegram/tgnet/tl/TL_stars.java` 中 `TL_starGiftUnique`、`resell_amount`、链上出售字段。
- 官方链上流程：`TMessagesProj/src/main/java/org/telegram/ui/Gifts/OnchainGiftSale.java`。
- 官方详情分流：`TMessagesProj/src/main/java/org/telegram/ui/Stars/StarGiftSheet.java` 的 `onBuyPressed()`。
- 官方普通礼物与 resale 支付方法：`TMessagesProj/src/main/java/org/telegram/ui/Stars/StarsController.java` 的 `buyStarGift()`、`getResellingGiftForm()` 和 `buyResellingGift()`。
