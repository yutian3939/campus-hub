---
name: 补充协议样本
about: 补全 docs/protocol/ 里的"未验证项"，这是最有价值的贡献
title: 'protocol: '
labels: 'protocol-sample'
assignees: ''
---

## 想验证哪一项

<!-- 从各 docs/protocol/*.md 末尾的"未验证项"里挑，例如： -->
<!-- - U净 moduleType 的完整枚举 -->
<!-- - 慧生活 /dev/end 是否必须主动调用 -->

## 设备与版本

- 运营商 / 设备：
- 官方 App 版本：
- Android 版本：

## 样本（必须是脱敏后的）

```bash
python scripts/redact.py capture.har > sample.json
```

```json
（粘在这里）
```

## 你的判断

<!-- 从样本里看出来的结论，以及不确定的地方 -->

## 复现条件

<!-- 什么操作会产生这个请求？有没有前置条件（已签约/已充值/设备空闲）？ -->
