# 协作指南

## 1. 这个项目适合谁参与

- 想给自己学校做同样事情的开发者
- 有 Android / Compose / BLE 经验的贡献者
- 能提供**真机抓包样本**的同学（比写代码更有价值）

## 2. 最有价值的贡献：样本

协议层目前有很多"未验证项"（见各 `docs/protocol/*.md` 末尾）。
**一份真实的请求/响应样本比一百行代码有用。**

请这样提供：

1. **不要**直接发原始抓包（里面有你的 token、手机号、设备号）
2. 用 `scripts/redact.py` 处理后再发：

```bash
python scripts/redact.py capture.har > sample.json
```

3. 在 issue 里说明：设备型号、App 版本、操作步骤、期望结果、实际结果

脱敏规则：token / 手机号 / 订单号 / 设备串号保留前 4 位与后 2 位，中间替换为 `****`。

## 3. 开发流程

```
fork → 新建分支 → 改 → 本地跑 ./gradlew check → PR
```

分支命名：

```
feat/ujing-ble-start
fix/pangguai-sign-empty-token
docs/hui798-verify-dev-end
```

### 3.1 PR 检查清单

- [ ] `./gradlew check` 通过（ktlint + 单测）
- [ ] 新增/修改的协议行为已在 `docs/protocol/` 更新
- [ ] 没有提交 `local.properties` / `keystore.properties` / `*.jks`
- [ ] 没有在日志里输出 token / 手机号 / 设备号
- [ ] 如果是 UI 改动，附截图（亮色 + 暗色）

### 3.2 Code Review 关注点

1. **安全性**：token 是否只在 Keystore；日志是否脱敏
2. **错误处理**：三家的"伪装错误"（如胖乖的"版本过低"）是否被正确识别
3. **物理约束**：BLE / 人工按键的步骤是否在 UI 上明确，不让用户误以为已完成
4. **可测性**：能否在没有真实账号的情况下用 fake 数据跑通

## 4. 代码约定

见 [BUILD.md §5](BUILD.md#5-代码规范)。补充几点：

### 4.1 命名

- 设备相关：`Washer`（U净）/ `Dispenser`（慧生活饮水机）/ `Dryer`（胖乖吹风机）
- 不要用 `Device1` / `Api2` 这类无意义命名
- 三家的 Dto 类名前缀：`Uj*` / `Hui*` / `Pg*`，避免在共享代码里混淆

### 4.2 状态建模

UI 状态一律用 `sealed interface`，不用一堆 `Boolean`：

```kotlin
// ❌
data class UiState(val loading: Boolean, val error: String?, val data: X?)

// ✅
sealed interface UiState {
    data object Loading : UiState
    data class Ready(val data: X) : UiState
    data class Failed(val reason: Failure) : UiState
}
```

### 4.3 BLE 代码

- 所有 GATT 操作串行化（单线程 dispatcher），Android BLE 栈不允许并发
- 每次 `writeCharacteristic` 后必须等回调再写下一包，不要 fire-and-forget
- 超时统一 15 s，超时要主动 `disconnect()` 释放资源
- 分帧写入的间隔（U净实测 1000 ms）做成常量，方便不同机型调

## 5. 不接受的贡献

- 绕过运营商计费、伪造订单、修改金额
- 代收资金、账号池、批量注册脚本
- 修改官方 APK 后分发
- 把这里的技术用于其他商业 App 的自动化刷单

这类 PR 会直接关闭，不解释。

## 6. 报告问题

Issue 模板要求：

```
设备 / 运营商：
App 版本：
操作步骤：
期望：
实际：
日志（脱敏后）：
```

**不要**在 issue 里贴完整 token。贴了会被我手动删掉，但可能已经被别人看到了。

## 7. 安全披露

如果发现本项目的实现会**泄露用户凭据**或有其他安全问题，
请发邮件而不是开公开 issue。见仓库 profile 的联系方式。

## 8. 关于 GPL

本项目是 GPL-3.0-or-later。这意味着：

- 你可以自由使用、修改、分发
- 分发修改版时**必须**同样开源
- 不能把代码拿去闭源商用

关于 UI：我们参考了 [FlClash](https://github.com/concord-net/FlClash)（GPL-3.0）的**设计语言**，
但没有复制其代码。设计参数（圆角 34.dp、主色 #007AFF）属于通用设计知识，不受版权保护。
如果你要在此基础上再引用 FlClash 的实际代码，请自行评估许可证兼容性。

## 9. 开发环境分享

想在真机上调试但没有设备？可以提供**脱敏后的 HAR**，
维护者会用 `mock/` 下的 fixture 补进测试用例。这样即使你没有那台机器也能贡献。

## 10. 路线图

见 [PLAN.md §6](PLAN.md#6-里程碑)。当前在 **M0（骨架）** 之前。

如果你只能做一件小事，建议从这个清单挑：

- [ ] 补全 `docs/protocol/u-jing.md` 的 `moduleType` 枚举（真机抓包）
- [ ] 验证慧生活 `/dev/end` 是否必须主动调用
- [ ] 验证胖乖 `/goods/normal/skus` 的完整字段（需 token）
- [ ] 写 `core:scan` 的域名路由单测
- [ ] 画第一个设备卡的 Compose 原型
