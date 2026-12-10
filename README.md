# CampusHub · 校园三合一

一个轻量、无广告的校园自助设备客户端，把学校宿舍里分属三家运营商的三台设备收进同一个 App。

| 设备 | 运营商 | 本项目覆盖 |
|---|---|---|
| 洗衣机 | U净（美的） | 扫码 → 选程序 → 支付 → BLE 近场启动 → 倒计时 |
| 饮水机 | 慧生活798（云多啦 / 康之源） | 扫码 → 授权计费 → 看余额/账单 |
| 吹风机 | 胖乖生活（企鹅科技） | 扫码 → 选时长 → 支付 → 蓝牙启动 → 倒计时 |

> **状态**：规划阶段。协议已实测验证，尚无生产代码。见 [docs/PLAN.md](docs/PLAN.md)。

---

## 为什么要做这个

三家 App 各自接了 **15、16、1 家**广告 SDK（按 APK 内类名前缀实测统计），三个包合计 **366 MB**。
打开一次要连关几个弹窗，稍不留神就跳转到购物软件。

这个项目只做一件事：**把这三台设备的操作链路重写成干净的界面**。

## 它不是什么

- ❌ 不是破解工具。所有请求都以**用户自己的账号**发出，费用照常支付给运营商。
- ❌ 不代收资金、不做账号池、不批量注册。
- ❌ 不修改、不重打包官方 APK。
- ❌ 不承诺"远程洗衣"。U净洗衣机的启动指令必须经**手机蓝牙**近场下发，
  人必须在机器旁。这是硬件约束，不是实现缺陷。
  （胖乖吹风机不同：设备在线时由云端下发启动，付款即转；只有设备离线才退回蓝牙。）

## UI

沿用 [FlClash](https://github.com/concord-net/FlClash) 的视觉语言：单一主色、
大圆角卡片、悬浮胶囊底栏、紧凑的移动端信息密度。
首页三张设备入口卡 + 一个统一扫码钮；底栏固定「主页 / 设置 / 关于」。
详见 [docs/design/UI.md](docs/design/UI.md)。

> FlClash 是 GPL-3.0。本项目**不复制其代码**，只对齐设计语言；因此不受其许可证传染。

## 快速开始

```bash
git clone <repo-url> && cd campus-hub
cp local.properties.example local.properties   # 填 Android SDK 路径
./gradlew :app:assembleRelease
```

产物 `app/build/outputs/apk/release/app-release.apk` **已签名、可直接安装**。

### 关于签名

仓库里带了一把**共享密钥**（`signing/campus-hub-shared.jks`），
所有人用它签出的 APK **签名一致，可以互相覆盖安装** —— 不会因为换了打的人就要卸载重装。

代价是：任何能看到这个仓库的人都能签出「你的手机认可的更新」。
个人自用没问题，**正式上架必须换私有密钥**。详见 [signing/README.md](signing/README.md)。

详见 [docs/BUILD.md](docs/BUILD.md)。

## 文档

| 文档 | 内容 |
|---|---|
| [docs/PLAN.md](docs/PLAN.md) | 范围、架构、里程碑、验收标准 |
| [docs/BUILD.md](docs/BUILD.md) | 环境、构建、调试、发布 |
| [docs/design/UI.md](docs/design/UI.md) | UI 规范与组件清单 |
| [docs/protocol/u-jing.md](docs/protocol/u-jing.md) | U净 洗衣机协议 |
| [docs/protocol/hui-798.md](docs/protocol/hui-798.md) | 慧生活798 饮水机协议 |
| [docs/protocol/pang-guai.md](docs/protocol/pang-guai.md) | 胖乖生活 吹风机协议 |
| [docs/COMMUNITY.md](docs/COMMUNITY.md) | 如何协作、代码规范、提交流程 |

## 免责声明

本项目为个人学习用途的非官方客户端，与美的、长沙云多啦、湖南康之源、杭州企鹅科技
均无关联。使用者需自行承担账号风险。请勿用于商业用途或任何形式的代收费。

## License

GPL-3.0-or-later
