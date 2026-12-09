# 方案规划

> 最后更新：2026-12-09　状态：规划完成，待动工

## 1. 范围

### 1.1 学校设备的实际分布（已确认）

三台设备**分属三家、互相独立**，不存在品类交叉：

| 设备 | 运营商 | 位置 |
|---|---|---|
| 洗衣机 | **U净** | 宿舍楼洗衣房 |
| 饮水机 | **慧生活798** | 楼道 |
| 吹风机 | **胖乖生活** | 宿舍楼道 |

因此本项目**只做三个单品类模块**，不实现胖乖的洗衣/饮水/淋浴、慧生活的洗衣机等
该运营商有但我们学校用不到的品类。

### 1.2 功能矩阵

| 能力 | U净 洗衣机 | 慧生活 饮水机 | 胖乖 吹风机 |
|---|---|---|---|
| 登录 | 手机号 + 短信 | 手机号 + 短信 / 支付宝授权 | 手机号 + 短信 |
| 扫码识别 | ✅ | ✅ | ✅ |
| 设备状态 | ✅ 空闲/运行/故障 | ✅ 在线/离线 | ✅ 各口空闲状态 |
| 选档 | ✅ 洗护程序 | — | ✅ 时长档位 |
| 下单 | ✅ | ✅ 授权计费单 | ✅ |
| 支付 | ✅ 拉起支付宝 / 余额 | ✅ 支付宝免密 或 拉起 | ✅ 余额 / 拉起 |
| **启动** | ⚠️ **必须 BLE 近场** | ⚠️ **人手按键** | ✅ **云端直接启动**（离线时才用蓝牙兜底） |
| 倒计时 | ✅ | ✅ 计时计费 | ✅ |
| 完成提醒 | ✅ | ✅ | ✅ |
| 账单 | ✅ | ✅ | ✅ |

只有 U净 和慧生活 各有一条真正的物理约束；胖乖没有。

### 1.3 明确不做

- 胖乖的洗衣机 / 饮水机 / 淋浴 / 充电桩模块
- 慧生活的洗衣机 / 淋浴模块
- 积分、签到、任务体系（收益已被运营商收紧，且有封号风险）
- 远程起机（硬件不支持）
- 代收支付、账号池、批量注册
- 修改或重打包官方 APK

## 2. 技术选型

| 层 | 选择 | 理由 |
|---|---|---|
| 语言 | Kotlin 2.x | 官方推荐，协程处理轮询/轮询式状态天然合适 |
| UI | Jetpack Compose + Material 3 | 与 FlClash 的设计语言一致（FlClash 用 Flutter，但设计语言可移植） |
| 导航 | Navigation Compose | 单 Activity |
| 网络 | OkHttp 4 + kotlinx.serialization | 三家都需要自定义 Interceptor 挂 header/签名 |
| 扫码 | CameraX + ML Kit Barcode | 纯本地识别，不上传图片 |
| 本地存储 | DataStore（偏好） + Keystore AES-GCM（token） | token 绝不能明文存 |
| 后台 | WorkManager（倒计时提醒） + 前台服务（BLE 会话） | 洗衣 40 分钟不能靠 Activity 存活 |
| BLE | Android BluetoothLeScanner / GATT | U净与胖乖都需要 |
| 依赖注入 | 手写容器（不引 Hilt） | 模块少，Hilt 的编译开销不值得 |
| 最低版本 | minSdk 26 / targetSdk 35 | BLE + Keystore 都够，覆盖足够 |

**为什么是原生而不是 Flutter**：扫码后要立刻起 BLE 会话、在后台维持 GATT 连接、
并要在 40 分钟内可靠唤醒提醒。这些在原生侧可控性明显更好。

## 3. 架构

### 3.1 模块划分（单 Gradle 工程，多 module）

```
:app                     壳 + 导航 + 首页
:core:net                共享 OkHttp、错误模型、重试、请求日志（脱敏）
:core:secure             Keystore 加解密、token 存取
:core:scan               CameraX + ML Kit + 二维码归属判断
:core:ble                BLE 扫描/连接/分帧写入的通用封装
:core:ui                 设计系统：色板、圆角、卡片、按钮、空态
:feature:ujing           洗衣机
:feature:hui798          饮水机
:feature:pangguai        吹风机
```

依赖方向：`feature:* → core:*`，core 之间单向，`feature` 之间**互不依赖**。

### 3.2 分层（每个 feature 内部）

```
data/       Api（Retrofit 接口） / Dto / Interceptor / TokenStore
domain/     Repository（把 Dto 映射成 UiModel，缓存、轮询）
ui/         Screen（Compose） / ViewModel（StateFlow<UiState>）
```

ViewModel 只依赖 domain 接口，便于在没有真机时用 fake 跑 UI。

### 3.3 共享抽象

```kotlin
// 三家设备在 UI 上统一成这个模型
sealed interface CampusDevice {
    val id: String
    val displayName: String
    val location: String?
    val status: DeviceStatus      // Idle / Busy(remainMin) / Fault / Offline
}

enum class StartMode { Cloud, BleNearby, ManualOnDevice }
```

`StartMode` 是首页给用户看的核心信息——它决定了"点完支付还要做什么"。

## 4. 协议摘要

完整内容见 `docs/protocol/`。三家的共同点：

1. **二维码都是明文 URL**，无签名无加密，本地解析即可，不需要扫码 SDK 之外的任何东西。
2. **都不需要 SSL Pinning 绕过**，直接 OkHttp 访问即可（三家均无 pinning）。
3. **登录都要短信验证码**，无法免交互。

| | U净 | 慧生活798 | 胖乖生活 |
|---|---|---|---|
| Base URL | `https://phoenix.ujing.online:4443/api/v1/` | `https://i.ilife798.com/api/v1/` | `https://userapi.qiekj.com` |
| 鉴权 | `Authorization: Bearer <JWT>` + `x-app-code: BA` | `Authorization: <token>` + `VersionCode` + `UA: Android_ilife798_<ver>` | header `Authorization` + body `token` |
| 签名 | 业务接口**无**签名 | 取水链路**无**签名 | **仅 `/goods/scan/v2`** 强制 |
| 二维码 | `q.ujing.com.cn/ucqrc/index.html?cd=<id>` | `i.hnkzy.com/q/1/<设备号>` | `h5.qiekj.com/skip?SN=<串号>` |

三家的支付宝小程序 appId（可用于跳转兜底）：

- U净 `2021002174638299`
- 慧生活798 `2019061465519660`
- 胖乖 `2018072460764274`（旧）/ `2021006136615166`（新）

## 5. 物理约束（2026-12-09 重新核实）

| 设备 | 约束 | 依据 | UI 处理 |
|---|---|---|---|
| U净 洗衣机 | 启动指令必须经手机 BLE 下发，人在机器旁 | `api/v1/ble/command/acquire` 取指令帧后写 GATT | 支付成功后进入"请靠近洗衣机"引导页 |
| 胖乖 吹风机 | **可以云端启动**；仅设备离线时才需要蓝牙兜底 | 反编译 `AfterPayUseAct`：只有 `mOffline && isBluetooth==1 && !bleConnected` 才中止 | 在线设备付完款直接启动；离线才显示"请靠近机器" |
| 慧生活 饮水机 | App 只授权计费，出水要按机器上的键 | 终端面板印有 `启动/暂停`、`退出/结算` | 授权成功后显示"请在饮水机上按键取水" |

> **修正记录**：早期版本把胖乖的 `isBluetooth: 1` 误读成"必须蓝牙启动"，
> 导致 M1 卡在一个不存在的阻塞上。实际读字节码的分支方向后确认：
> 该字段只在**设备离线**时才有意义。用户的实际体验（付款后立刻出风）
> 与修正后的结论一致。

**设计原则**：不要让用户点了按钮以为已经启动，结果机器没动。
每个真正的物理步骤都要有明确前置提示和成功/失败回执；
但**不要把不存在的约束当成产品限制**，那会白牺牲体验。

## 6. 里程碑

### M0 · 骨架（✅ 已完成 2026-12-09）
- [x] Gradle 多模块工程、Compose 主题、设计系统组件
- [x] 扫码页（CameraX + ML Kit）+ 域名归属判断
- [x] 设备卡片组件（`CampusCard` / `StatusBadge` / `SectionBlock`）
- **验收**：扫三种二维码，能分别路由（U净/慧生活当前提示"未接入"）

### M1 · 胖乖吹风机（🟡 进行中）
- [x] 短信登录、token 加密存储（Keystore AES-GCM）
- [x] `scan/v2` 签名、设备详情、时长档位
- [x] 下单 → 支付（余额 / 拉起支付宝）→ 轮询订单状态
- [x] **云端启动**（`/trade/order/start` → `/machine/sync` 轮询）
- [x] 离线设备的蓝牙兜底分支（`isBluetooth=1` 且 `4204` 时才走）
- [x] 倒计时
- [ ] 后台唤醒与通知（当前倒计时随进程存活）
- [ ] 支付宝 deeplink 实际拉起（`prePay` 已拿到 orderString）
- **验收**：从扫码到吹风机出风，全程不打开官方 App ← 待真机验证

### M2 · U净洗衣机（未开始）
- [ ] 短信登录（含验证码 HMAC 签名）
- [ ] 扫码、门店/设备列表、洗护程序
- [ ] 下单、支付、`prepareToStartForBLEAndCheckWP`
- [ ] BLE 启动（`ble/command/acquire` 分包写入）
- [ ] 运行状态轮询、完成通知、订单历史
- **验收**：同上，且能正确显示"还需 X 分钟"

### M3 · 慧生活饮水机（未开始）
- [ ] 双 token（`ApplicationType: 1,1` / `1,5`）
- [ ] 扫码 → `dev/start` 授权 → `dev/end` 结算
- [ ] 余额、账单列表
- [ ] 支付宝免密引导（跳官方完成签约）
- **验收**：授权后能在饮水机按键出水，结束后账单正确

### M4 · 收尾（未开始）
- [ ] 统一首页（三张卡片 + 一个扫码按钮）
- [ ] 本月花费聚合、桌面小组件
- [ ] 错误文案、离线态、无网络兜底
- [ ] 打包、签名、发布

**当前状态**：M0 完成，M1 除了 BLE 都已打通。
debug/release 均可构建，release 21.6 MB，40 个单测通过，CI 绿。

## 7. 风险与对策

| # | 风险 | 影响 | 对策 |
|---|---|---|---|
| 1 | 无官方授权 | 账号可能被封 | 自用为主；开源但声明非商用；不做高频轮询 |
| 2 | 胖乖**单 token 制** | 用户开官方 App 后本客户端掉线 | 静默重登 + 启动页明确提示；token 存 Keystore |
| 3 | 协议随时变更 | 整块功能失效 | base URL / UA / 签名字段全部走配置；接口层集中，改动面小 |
| 4 | 短信验证码不可免交互 | 无法做"一键登录" | 只支持单账号单会话，不做账号池 |
| 5 | BLE 分帧协议可能因机型不同 | 启动失败 | 先做云端可启动的设备；BLE 失败可降级到官方小程序 |
| 6 | 慧生活积分盐值不可得 | 积分功能不可用 | 明确 out of scope |
| 7 | 校园卡/免密签约只能在官方完成 | 首次使用多一个跳转 | 首次引导一次性完成，之后免密 |

## 8. 验收标准（整体）

1. 三个设备各自完成一次完整闭环，全程不打开官方 App（BLE 启动失败时允许降级）。
2. 冷启动到扫码页 ≤ 1.5 s；无开屏、无插屏、无信息流广告。
3. token 不以明文出现在任何存储或日志中。
4. APK 体积 ≤ 25 MB。
5. 洗衣/吹风计时结束能准时推送通知（±10 s）。

## 9. 开放问题

- [ ] U净 BLE 分帧协议的完整还原（需真机抓包 + 单步验证）
- [ ] 胖乖离线兜底的 `bleCmd` 格式（**只影响离线设备**，在线设备不受影响）
- [ ] 慧生活 `dev/end` 是否必须 App 主动调，还是机器侧自动结算
- [ ] 三家账号能否同时在线（影响是否需要"先退出再登录"引导）

这些都需要真机 + 真实账号，动工后再逐项收敛。

### 9.1 关于胖乖启动的修正（重要）

**早期版本错误地认为"胖乖必须蓝牙启动"，已证伪。**

反编译 `AfterPayUseAct` 的启动分支后确认：只有
`设备离线 && isBluetooth == 1 && 蓝牙未连接` 三个条件同时成立才会中止；
在线设备一律走云端 `popShop` → `/trade/order/start`。

所以现在的实现顺序是：

1. 支付成功 → 调 `/trade/order/start`
2. 轮询 `/machine/sync` 到 `true` → 进入倒计时
3. 只有 `deviceErrorCode == "4204"` 且 `isBluetooth == 1` 才提示"走到机器旁"

`machine/encryption/cmd` + `machine/bluetooth/report` 作为离线兜底保留，
但**不是主路径**，其 `bleCmd` 格式仍未验证 —— 只影响离线场景。
