# U净 · 洗衣机协议

> 目标设备：美的 `GF08WADY` 一类滚筒机（`U净 inside`）
> App 版本：`com.midea.vm.washer` 2.4.21
> 证据级别：〔实测〕本机验证 / 〔本地〕APK 静态分析 / 〔推测〕未验证

---

## 1. 基本信息

| 项 | 值 |
|---|---|
| 包名 | `com.midea.vm.washer` |
| 厂商 | 美的 / 无锡小净共享网络科技 |
| 加固 | 有壳（`com.kiwivm.security.StubApplication`），但业务逻辑在 `assets/washer/*.js` 明文 bundle 里 |
| API 基地址 | `https://phoenix.ujing.online:4443/api/v1/` |
| 鉴权 | `Authorization: Bearer <JWT>` + `x-app-code: BA` |
| 业务签名 | **无** |
| SSL Pinning | **无** |

### 1.1 端口陷阱〔实测〕

| 端口 | 结果 |
|---|---|
| `:443` | `/config/getConfigUrlByQrCodeV2` → **404**；`/devices/scanWasherCode` → 401 |
| `:4443` | 上述接口均正常；无 token 时 `scanWasherCode` → `{"code":402,"message":"Token无效"}` |

**必须用 4443。** 误用 443 会得到 404 或语义错误的 401。

---

## 2. 二维码

〔实测〕实物扫码原文：

```
https://q.ujing.com.cn/ucqrc/index.html?cd=774903240220119715
```

- `cd` = 设备编码，纯数字。
- **不需要解析**：整个 URL 原样 POST 给 `devices/scanWasherCode` 即可。
- 另有小天鹅机型：`http://app.littleswan.com/u_download.html?type=Ujing&uuid=...`

### 2.1 免费的小程序跳转接口〔实测〕

落地页 `ucqrc/index.html` 是个纯 JS 跳板，其中调用的接口**不需要任何 token**：

```
POST https://phoenix.ujing.online:4443/api/v1/config/getConfigUrlByQrCodeV2
Content-Type: application/json
{"env": "alipay" | "wechat" | "unionpay" | "other", "qrCode": "<整条二维码URL>"}
```

实测响应（`env: alipay`）：

```json
{"code":0,"message":"success",
 "data":"alipays://platformapi/startapp?appId=2021002174638299&page=pages/home/home&query=qrCode%3Dhttps%253A%252F%252Fq.ujing.com.cn%252Fucqrc%252Findex.html%253Fcd%253D774903240220119715"}
```

→ **U净 支付宝小程序 appId = `2021002174638299`**

用途：
1. 拿到 appId（已拿到）
2. 当作**二维码归属判断器**：任意二维码 URL 打一下，返回的 scheme 里带 appId
3. BLE 启动失败时，作为兜底跳转

> 注意：`qrCode` 必须传**整条 URL**。传裸 `cd` 值返回 `{"error":{"code":500,"message":"未知错误"}}`。

---

## 3. 鉴权

### 3.1 请求头〔本地〕

```http
x-app-code: BA        # washer=BA, water=CA, shower=DA, aircon=EA, hairdryer=FA, quickwindow=QA
Authorization: Bearer <JWT>
x-app-version: <ver>
content-type: application/json
```

`x-app-code` 是**分组路由**，不是设备类型标识。洗衣机必须用 `BA`（Android）或 `BI`（iOS）。

### 3.2 登录

手机号 + 短信验证码。取验证码接口是**唯一**带签名的：

```
signature = Base64(HMAC-SHA256(key, nonce + timestamp))
key = T3pAWrBqKzS2GC7LKQbIDN2xkWEYzTS/nrHdYfbTkHU=
```

业务接口**全部不需要签名**，抓到的请求可原样重放到 JWT 过期。

〔推测〕旧版还有 `GET /api/v1/captcha`，三参数传常量 `AFS_SWITCH_OFF` 可绕滑块。未在 2.4.21 上验证。

---

## 4. 核心接口

### 4.1 扫码（入口）

```
POST /devices/scanWasherCode
{"qrCode": "https://q.ujing.com.cn/ucqrc/index.html?cd=..."}
```

返回里关键的 `moduleType` 决定后续走哪条启动路径（见 §5）。

### 4.2 设备与程序

```
GET /app/washer/devices/program/info?deviceId=<id>   洗护程序 + 价目表
GET /app/washer/store/info?storeId=<id>
GET /app/washer/store/waitTime?storeId=<id>
GET /stores/near?lont=<经度>&lat=<纬度>              ★ 注意参数名是 lont
GET /devices/reserve
GET /devices/{deviceId}
```

> **坑**：纬度参数名是 `lont` 不是 `lon`。写错会被当作未传，返回默认区域。

### 4.3 订单

```
POST /orders/create
GET  /orders/{orderId}/detail
GET  /orders/running
GET  /orders/history
POST /orders/{orderId}/cancel
GET  /orders/{orderId}/control/start
GET  /orders/{orderId}/control/stop
GET  /orders/{orderId}/control/continue
GET  /orders/{orderId}/control/restart
GET  /orders/{orderId}/control/selfClean
```

### 4.4 支付

```
GET  /payment/methods
GET  /payment/arguments          ★ 是 GET 不是 POST
```

### 4.5 启动前检查（BLE 路径）

```
GET  /app/orders/{orderId}/prepareToStartForBLEAndCheckWP
```

### 4.6 BLE 指令

```
POST /ble/command/acquire        {macAddress, command}  → 返回要写入 GATT 的分包
POST /ble/data/report            {macAddress, ...}      执行结果回传
POST /ble/history/report
POST /ble/data/report/nordic                             Nordic 方案专用
POST /ble/log/create
```

---

## 5. 启动：为什么必须靠近机器

〔本地〕`assets/washer/home.js` 里扫码后按 `moduleType` 分三条路：

```js
if ([1].includes(r.moduleType))        return connectNodic(r);       // Nordic BLE
else if ([4,5].includes(r.moduleType)) return handleNBBLELogic(r, 1); // NB-BLE
else                                   return connectedNB2G(r);       // NB-IoT / 2G
```

`getCommandAcquire` 的入参就是 `{macAddress, command}`，返回的是**要写进 BLE 特征值的数据包**，客户端再分包写入：

```js
E = async (t) => {
  const u = { macAddress: L.macAddress, command: t };
  const c = await getCommandAcquire(u);        // 服务端签发
  for (const pkg of c) { await writeBleChunks(d, pkg.packages); await delay(1000); }
}
```

〔本地〕`assets/washer/bluetoothConnect.js` 中的 GATT 常量：

```
Service       4A323000-79A1-44DE-A67E-11071F138630
Characteristics 4A320001 ~ 4A32000B
```

**结论**：启动指令由服务端**生成**，但**下发**必须经手机蓝牙。
纯 HTTP 无法远程启动洗衣机。这是硬件设计（防误启动、防远程刷单），不是可绕过的实现细节。

### 5.1 UI 必须体现

- 支付成功 ≠ 已启动。
- 进入"请靠近洗衣机"引导页 → 扫描 → 连接 → 下发 → 收到回执才显示"已启动"。
- 失败要能重试，也要能降级为"打开官方小程序完成启动"。

---

## 6. 错误码

| code | 含义 | 处理 |
|---|---|---|
| 0 / 200 | 成功 | — |
| 401 | JWT 缺失/无效 | 重新登录 |
| 402 | Token 无效 | 重新登录 |
| 1012 | 验证码发送太频繁 | 提示等待 |
| 1603 | 未找到设备 | 检查二维码/设备号 |
| 20002 / 20003 | 已有进行中订单 | 跳转到该订单 |
| `{}`（HTTP 200 无 code） | **服务端静默拒绝** | 见下 |

> **坑**：服务端会用"空对象"静默拒绝。典型触发是订单已 RUNNING 时重复请求启动。
> 必须把 `{}` 当作**明确的失败**，不能当成解析异常吞掉。

---

## 7. 其他已知坑〔子代理实测〕

1. `deviceId` 是平台 ObjectId，**不是 MAC**。BLE 上报填 MAC 会返回 1603。
2. 布尔字段服务端返 `0/1` 数字，强类型 JSON 解析会炸。
3. `orderId` / `status` 有时字符串有时数字。
4. BLE 地址是 **Random Static Address**（首字节 `0xE2`），必须扫描后再连。
5. 首连返回 `status=62` → stopScan 后 delay(400ms) 重试。
6. 无订单号时 BLE 上报不会签发指令 → 会**假成功**。
7. 洗衣模式 ID 必须从 `program/info` 动态取，不能硬编码。

---

## 8. 未验证项

- [ ] `moduleType` 的完整枚举（只知道 1 / 4,5 / 其他）
- [ ] `bleCmd` 分包协议与校验方式
- [ ] 是否支持支付宝免密代扣（接口层有 `skipPay`/`paymentSigned`，但公开实现均反馈洗衣机业务未开通）
- [ ] 2.4.21 的加固类型（本地确认有壳，未确认具体厂商）
