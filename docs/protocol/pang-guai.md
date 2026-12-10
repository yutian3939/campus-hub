# 胖乖生活 · 吹风机协议

> 目标设备：宿舍楼道共享吹风机（屏显「1号:空闲 2号:空闲」）
> App 版本：`com.qiekj.user` 1.151.1
> 证据级别：〔实测〕本机验证（含真实设备数据）/ 〔本地〕APK 静态分析

---

## 1. 基本信息

| 项 | 值 |
|---|---|
| 包名 | `com.qiekj.user` |
| 厂商 | 杭州企鹅科技有限公司（`qiekj.com`） |
| 加固 | **无**（仅混淆），`dexdump` 可直接读字节码 |
| API 基地址 | `https://userapi.qiekj.com` |
| 请求格式 | 表单 POST，`application/x-www-form-urlencoded;charset=UTF-8` |
| 鉴权 | header `Authorization: <token>` + body `token=<token>` **双份** |
| 业务签名 | **仅 `/goods/scan/v2` 强制校验** |
| SSL Pinning | **无**（但有 `network_security_config` 只信系统证书） |
| 广告 SDK | **15 家** |

---

## 2. 二维码〔实测〕

实物原文：

```
https://h5.qiekj.com/skip?SN=865403068317270
```

### 2.1 字段名陷阱

`DeviceCodeParser` 依次尝试 `IMEI` → `NQT` → `SN`，但**服务端按字段名分别查不同的库**：

| 请求体 | 结果 |
|---|---|
| `NQT=865403068317270` | `{"code":4000,"msg":"设备未绑定"}` |
| **`SN=865403068317270`** | **`{"code":0,"msg":"成功"}`** |
| `IMEI=865403068317270` | `{"code":4000,"msg":"设备未绑定"}` |

**必须原样把二维码里的 key 传回去**，不能统一改名成 `NQT`。

### 2.2 其他形态

| 形态 | 示例 / 说明 |
|---|---|
| `SN` | `?SN=<串号>`（本项目设备） |
| `NQT` | `?Company=qiekj&CommunicateType=1&Ver=4&NQT=<uuid>` |
| `IMEI` | `?IMEI=<串号>` |
| apwork | `apwork.cn/scan/qie?<IMEI>` |
| 中卡机器 | 纯数字串（按 IMEI 处理） |

---

## 3. 签名（★ 实测跑通）

### 3.1 算法

```kotlin
fun sign(path: String, token: String?, timestampMs: Long, version: String): String {
    val raw = buildString {
        append("appSecret=").append(SECRET)
        append("&channel=android_app")
        append("&timestamp=").append(timestampMs)
        if (!token.isNullOrEmpty()) append("&token=").append(token)   // ★ 见坑 1
        append("&version=").append(version)
        append("&").append(path)                                       // 带前导斜杠
    }
    return sha256Hex(raw)   // 64 位小写 hex
}
```

结果放 header `sign`，`timestamp` 同时放 header `timestamp`（13 位毫秒）。

### 3.2 密钥

```
Base64 : bkZVOXBiRzhZUW9BZTFrRmgrRTdleXJkbFNMZ2x3RUplQTB3d0hCMWo1bz0=
明文   : nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o=
```

硬编码在 `com.qiekj.user.http.interceptor.HeadInterceptor` 的静态初始化里，
base64 解码后作为字段值。

### 3.3 两个坑（都会伪装成「版本过低」）

**坑 1：空 token 时必须整段省略 `&token=`**

```
✅ 正确（未登录）：...&timestamp=1796819889436&version=1.151.1&/goods/scan/v2
❌ 错误（多一个空参数）：...&timestamp=...&token=&version=...&/goods/scan/v2
```

后者签名一定不通过，返回 `{"code":-1,"msg":"版本过低，请升级APP后再使用"}`。

**坑 2：`version` 必须和 header `Version` 完全一致**

不一致同样返回"版本过低"。这个文案**和版本号毫无关系**，是签名失败的统一伪装。

### 3.4 只在哪里需要签名

| 接口 | 是否校验 sign |
|---|---|
| `/goods/scan/v2` | ✅ **强制** |
| `/goods/normal/details` | ❌ 连 token 都不需要 |
| `/goods/normal/skus` | ❌（但要 token） |
| `/trade/preview/v2`、`/trade/create` | ❌ |
| `/pay/ticket/getAvailablePayTypeList`、`/pay/unify/prePay` | ❌ |
| `/user/info`、`/order/list`、`/shop/outline/v2` | ❌ |

〔本地〕`HeadInterceptor` 里另有一段：仅对 `/goods/shower/unlock`、`/goods/water/unlock`、
`/trade/create` 追加 `categoryCode` / `imei` / `lat` / `lng` 进签名串——说明这三个是风控敏感接口。

---

## 4. 实测拿到的设备档案

`/goods/scan/v2` 用 `SN` 命中后 → `/goods/normal/details`（**完全不需要 token**）：

```json
{
  "goodsId": 1100689508,
  "name": "4楼右边",
  "categoryCode": "03",
  "categoryName": "吹风机",
  "orgName": "南四栋",
  "brandName": "武汉科技大学吹风机",
  "soldState": 1,
  "payTypes": [1, 2, 6],
  "payment": "before",
  "deviceErrorCode": null,
  "remainTime": 0,
  "isBluetooth": 1,
  "isReserve": 1,
  "supportAppUserFinish": false,
  "imei": "865403068317270",
  "deviceId": 51288907,
  "communication": "serial",
  "machineId": "202308281615089880000215450428183",
  "shopId": "202308281610570000015450476602",
  "orgId": 200082921,
  "extAttr": "{\"version\": \"2\", \"cardSupport\": false}"
}
```

### 4.1 `isBluetooth: 1` 的真实含义（★ 2026-12-09 修正）

**早期结论是错的。** 之前判断为"起机必须用蓝牙"，实际反编译 `AfterPayUseAct`
的「点击启动」分支后，字节码是这样的：

```
0865  invoke-direct AfterPayUseAct.getMOffline():Z
0869  if-eqz v0, 0882       ; if (mOffline == false) goto 0882
086d  invoke-virtual LockingAct$Companion.isBluetooth():I
0872  if-ne v0, v2, 0882    ; if (isBluetooth != 1) goto 0882
0876  invoke-virtual BleHelper.isConnected():Z
087a  if-nez v0, 0882       ; if (isConnected) goto 0882
087c  const-string "蓝牙连接失败,请点击下面提示连接后使用"
087e  invoke-static ToastKxtKt.toast(...)
0881  return                 ; ★ 唯一的中止点
0882  invoke-static AfterPayVm.popShop(...)   ; 云端启动
```

等价代码：

```kotlin
if (mOffline == true) {              // 只有设备离线时才检查蓝牙
    if (isBluetooth == 1) {          // 且这台设备支持蓝牙兜底
        if (!BleHelper.isConnected()) {
            toast("蓝牙连接失败")
            return                    // 唯一会中止的地方
        }
    }
}
// 其余全部情况都走云端启动：
//   在线设备（mOffline == false）
//   离线但不支持蓝牙的机型
popShop(shopId, goodsId, tradeMain, ...)
```

**结论**：`isBluetooth: 1` 表示「设备离线时可用蓝牙做近场兜底」，
**不是**「在线使用也必须蓝牙」。在线设备付完款由服务端直接下发启动，
这与用户的真实体验一致（付款完成吹风机立刻转）。

因此本项目的实现：

- **主路径**：支付成功后调 `/trade/order/start` 云端启动 → 轮询 `/machine/sync`
- **兜底路径**：仅当 `deviceErrorCode == "4204"`（离线）**且** `isBluetooth == 1`
  时，才提示用户走到机器旁用蓝牙

启动相关接口：

| 接口 | 用途 |
|---|---|
| `POST /trade/order/start` | **主启动**，参数 `shopId` / `goodsId` / `tradeMain` / `orderNo` |
| `POST /machine/sync` | 轮询启动结果，返回 `true` 即已启动 |
| `POST /machine/device_is_start` | 查询设备是否在运行 |
| `POST /machine/encryption/cmd` | 离线兜底：取 `bleCmd` |
| `POST /machine/bluetooth/report` | 离线兜底：回报蓝牙下发结果 |

---

## 5. 核心接口

### 5.1 扫码与设备

```
POST /goods/scan/v2          {SN|NQT|IMEI}          ★ 需签名
POST /goods/normal/details   {goodsId}              无需 token
POST /goods/normal/skus      {goodsId}              需 token → 时长档位
POST /goods/latestUsed
POST /shop/outline/v2
```

### 5.2 订单

```
POST /trade/preview/v2       {items, promotions, isAutoSelectPromotion:0}
POST /trade/create           {items:[{goodsId,skuId,soldType:1,amount,num}], promotions:[...]}
                             → {tradeNo, orderId, tradeType}
POST /order/sync             {orderNo, payType}   → messageId
POST /machine/sync           {msgId}              轮询至 true
POST /order/pay_status       {orderNo, payType}
POST /order/detail           {orderId}            ★ 只认 orderId，不认 orderNo
POST /order/list
POST /order/cancel           {orderId}
```

### 5.3 支付

```
POST /pay/ticket/getAvailablePayTypeList  {goodsId, shopId, orgId, imei, categoryCode}
POST /pay/unify/prePay                    {orderNo, payType, returnPath}
POST /pay/unify/pay                       {orderNo, payType:2}   余额直扣
POST /pay/payType/allowed
POST /alipay/signUrl                                          免密签约
```

`payType` 实测值：

| 值 | 含义 |
|---|---|
| 1 | 支付宝 |
| 2 | 余额 |
| 3 | 微信 |
| 6 | 招行 |
| 13 | 支付宝（`pay/ticket` 返回） |
| 31 | 微信（`prePay` 要传这个） |
| 32 | 微信（`pay/ticket` 返回） |

> **坑**：`pay/ticket` 返回的 `13/32` 和 `prePay` 需要的 `31` 不一致。
> 以 `pay/ticket/getAvailablePayTypeList` 的返回为准，但 `prePay` 时注意映射。

### 5.4 档位与时长（吹风机实测结构）

`/goods/normal/skus` 返回的**一个 SKU 就是一个吹风口**，不是一档时长：

```json
{"skuId":1054263880,"name":"左边1号","feature":"左边1号吹风机",
 "price":"1.00","unit":"1","stockState":1,
 "extAttr":"{\"amount\":{\"min\":\"0\",\"max\":\"30\",\"step\":\"5\",\"acquiescence\":\"10\"},
             \"perPrice\":[{\"specId\":0,\"price\":\"0.4\",\"time\":\"2\"},
                          {\"specId\":1,\"price\":\"0.6\",\"time\":\"3\"},
                          {\"specId\":2,\"price\":\"0.8\",\"time\":\"4\"},
                          {\"specId\":3,\"price\":\"1\",\"time\":\"5\"}]}"}
```

要点：

- **`price` 是字符串**（`"1.00"` 不是 `1.0`），类型写错会导致整个列表解析失败，
  界面拿不到价格——这正是我们踩过的坑。
- 真正的时长-价格表在 **`extAttr`（JSON 字符串）里的 `perPrice`**，
  按 `time` 分钟 → `price` 元。
- `feature` 是口位名（`左边1号吹风机` / `右边2号吹风机`），`name` 是简称。
- `unit`、`amount.min/max/step/acquiescence` 看起来是通用字段，
  吹风机实际用 `perPrice` 计价，别拿 `amount` 当分钟数用。

### 5.5 ⚠️ 未确认：分钟数怎么传给服务端

实测 `/trade/preview/v2` 在 `items.amount` 传 1/2/3/4/5、`num` 传 1/5
的各种组合下，`realPrice` **恒为 SKU 牌价 1.00**，不会变成 0.4/0.6/0.8。

`GoodsItem` 实体字段只有
`goodsId / skuId / skuName / soldType / amount / originPrice / discountPrice /
realPrice / skuNameForOther / skuFeature / goodsCategory /
goodsSubCategoryCommunication / goodsExt`，**没有 specId**，
`perPrice` 里的 `specId` 在客户端侧没有对应入参。

**已确认（2026-12-10，用户对照官方小程序）**：`perPrice` 给出的
2/3/4/5 分钟 = ¥0.4/0.6/0.8/1 这个价目表是**对的**。
也就是说 `extAttr.perPrice` 可以放心当展示数据用。

**仍未确认**：实际扣款是按 `amount`（分钟数）算，还是统一按 SKU 牌价 1.00 收。
preview 恒返回牌价只能说明"它没看懂时长参数"，不能反推真实计费。

当前实现的取舍：

1. 界面按 `perPrice` 展示 4 档时长与价格（数据来自服务端，不编造）
2. 下单时 `amount` 传所选分钟数（最合理的假设）
3. **不把 preview 的差异当错误报警**。preview 不认时长是接口已知行为，
   之前每到非最贵档就弹红字，等于每次选 2/3/4 分钟都误报一次
   （2026-12-10 修）。现在只有返回值和「价目表」「口位牌价」都对不上时才算异常；
   正常情况只在按钮下用灰字写一句「实际扣款金额以支付宝支付页为准」
4. 首次真机付款建议选最便宜的 2 分钟（¥0.4），付款后对一下账单，
   就能确定到底是哪种计价

这条一旦确认，把结论补进本节即可，不用改结构。

```
POST /machine/encryption/cmd       → bleCmd
POST /machine/bluetooth/report     → 回传结果
POST /machine/aliIotStatus
POST /machine/function/listState
```

---

## 6. 鉴权与登录

### 6.1 短信登录

```
POST /common/sms/sendCode    {phone, template:'reg'}
POST /user/reg               {channel:'android_app', phone, verify}
                             → {code:0, data:{token:"<32位hex>"}}
```

〔子代理实测〕**已注册手机号不校验验证码**（传 `0000`/`1234` 都能拿到 token）。
未注册号码返回：

```json
{"code":0,"data":{"token":null,"forceBind":true,"forcedBindToken":"..."}}
```

必须绑定微信/支付宝换正式 token。

### 6.2 单 token 制（最大的产品问题）

同一账号重复 `/user/reg` 会返回**不同 token，旧 token 立即失效**。

→ 用户只要打开一次官方 App，本客户端立刻掉线。

**对策**：
- token 存 Keystore，启动时静默试探，失效则引导重登
- 首次启动就明确告知「请勿同时使用官方 App」
- 失败时不要无声重试，要让用户知道发生了什么

---

## 7. 错误码

| code | 含义 | 处理 |
|---|---|---|
| 0 | 成功 | — |
| 2 / 401 | 未登录 / token 失效 | 重登 |
| -1 | **多半是签名失败**（文案是"版本过低"） | 检查签名串 |
| 12 | 功能未上线 | 该设备不支持此操作 |
| 2128 | 有未支付订单 | `data.incompleteOrderId` → 先去 `/order/cancel` |
| 4000 | 设备未在平台绑定 | 联系商家 |
| 1012 | 验证码太频繁 | 等待 |

### 7.1 设备状态码 `deviceErrorCode`

| 值 | 含义 |
|---|---|
| `null` | **空闲** |
| `"2"` | 工作中 |
| `"7"` | 被预约 |
| `"4204"` | 离线 |
| `"4107"` / `"4111"` | 故障 / 停用 |
| `"5023"` | 休息中 |
| `"-100"` | 连接超时 |

`remainTime > 0` 表示还在运行，值是剩余分钟。

---

## 8. 其他坑

1. `/order/detail` **只认 `orderId`**，传 `orderNo` 永远查不到。
2. `trade/create` 一旦成功订单就真实存在，不付款必须 `/order/cancel`，不能重复下单。
3. `promotions` 传 `forbiddenPromotionTypes=""` 让服务端自动选券，否则会留下小额未支付订单（→ 2128）。
4. 必须先调 `/pay/ticket/getAvailablePayTypeList`，服务端对未开通渠道返回空支付串但不报错。
5. 微信 `prepayParam` 里不带 appid，拉 `weixin://wap/pay` 要补 `wxd1eab8ed00ec3c5b`。

---

## 9. 未验证项

- [ ] `machine/encryption/cmd` 返回的 `bleCmd` 具体格式与分帧规则
- [ ] 吹风机设备的 `categoryCode=03` 下 SKU 字段的确切结构（`/goods/normal/skus` 需 token 才能取）
- [ ] 免密代扣在吹风机业务上是否开通
- [ ] `machine/boot` / `machine/getStartCmd`（H5 引用但直接请求 404）
