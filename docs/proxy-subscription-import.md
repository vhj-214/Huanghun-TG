# 机场订阅导入（内置代理）

## 这是什么

在「设置 → 数据和存储 → 代理」里多了一行 **机场订阅**。填入订阅地址后，客户端会自己把节点抓下来，
写进 Telegram 原生的代理列表并直接连接。

整条链路走 Telegram 自己的 MTProto / SOCKS5 代理实现（`ConnectionsManager.setProxySettings`），
不需要 `VpnService`，不会出现系统 VPN 图标，也不会和其它 VPN 应用抢隧道。

## 支持的订阅格式

逐行解析，名称前缀会被忽略（例如 `香港 01 | tg://proxy?...`）：

| 写法 | 说明 |
| --- | --- |
| `tg://proxy?server=...&port=...&secret=...` | MTProto 代理 |
| `https://t.me/proxy?server=...&port=...&secret=...` | MTProto 代理分享链接 |
| `tg://socks?server=...&port=...&user=...&pass=...` | SOCKS5 |
| `socks5://user:pass@host:port` | SOCKS5 |
| `mtproto://host:port?secret=...` | MTProto |
| `host:port` / `host:port:secret` | 纯文本节点 |

如果整份订阅是一段 Base64（不少机场这么做），客户端会先解码再按上面的规则解析。

> 说明：Telegram 客户端只能直接使用 MTProto 与 SOCKS5 两类代理。vmess / vless / trojan / ss
> 需要额外的协议实现和本地转发引擎，不属于本次移植范围；Mango 的内置代理同样只处理
> MTProto / SOCKS5 链接。

## 行为

1. **保存并同步**：抓取订阅 → 去重 → 写入代理列表 → 标记为「订阅节点」。
2. 首次导入会自动启用代理，并选中第一个节点。
3. 节点多于一个时自动打开「自动切换代理」，由 `ProxyRotationController` 按延迟挑选可用节点。
4. 订阅里已经下线的节点会在下次同步时清掉（当前正在使用的保留）。
5. 应用启动时，如果距离上次同步超过 30 分钟，会在后台静默同步一次。
6. 关闭订阅（清空地址或点「清除」）只删除订阅导入的节点，不影响手动添加的代理。

## 代码位置

| 文件 | 作用 |
| --- | --- |
| `com/Huanghun/HuanghunProxySubscription.java` | 订阅地址管理、抓取、解析、导入、自动启用 |
| `com/Huanghun/BuiltInProxyClient.java` | 增加订阅节点的指纹集合，与服务器下发的托管节点分开记录 |
| `org/telegram/ui/ProxyListActivity.java` | 新增「机场订阅」行与配置弹窗 |
| `org/telegram/messenger/ApplicationLoader.java` | 启动时注册后台同步 |
| `res/values*/strings_huanghun_proxy.xml` | 中英文文案 |

## 限制

- 只接受 `http` / `https` 订阅地址，避免 `file://` 读到本地文件。
- 订阅响应上限 2 MB，超时 15 秒。
- 解析失败的节点会被静默跳过，不会影响其它节点导入。
