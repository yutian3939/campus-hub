# 开发与构建

## 1. 环境要求

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | **17** | AGP 8.x 要求 |
| Android SDK | Platform 35 + Build-Tools 35.0.0 | `targetSdk 35` |
| Android Studio | Ladybug 或更新 | 建议，非必须 |
| Gradle | 8.9+（随 wrapper 提供） | 不要用系统 Gradle |
| Kotlin | 2.0.x | 随插件 |
| 设备 | Android 8.0（API 26）及以上，**需支持 BLE** | 模拟器无蓝牙，只能测 UI |

本机已验证的路径（供参考，按自己环境替换）：

```
JDK    D:\Java\zulu-jdk17
SDK    D:\Android\Sdk
```

## 2. 首次构建

```bash
git clone <repo-url> && cd campus-hub

# 1) 本地配置
cp local.properties.example local.properties
#   编辑 local.properties：
#   sdk.dir=D:\\Android\\Sdk

# 2) 编译
./gradlew :app:assembleDebug

# 产物
app/build/outputs/apk/debug/app-debug.apk
```

Windows 用 `gradlew.bat`。

### 2.1 构建环境踩过的坑（2026-12 实测）

这些都是在真机上验证过的，照着抄能少走弯路：

| 现象 | 原因 | 处理 |
|---|---|---|
| `Failed to install build-tools;34.0.0 ... licences not accepted` | AGP 8.7.3 自带默认 build-tools 34，本机只有 35 | 每个 module 显式写 `buildToolsVersion = "35.0.0"` |
| `Backend Internal error: Couldn't inline method call 'remember'` | feature 模块没应用 Compose 编译器插件 | 加 `id("org.jetbrains.kotlin.plugin.compose")` **并且** `buildFeatures { compose = true }` |
| `Unresolved reference 'map'`（ApiResult 扩展） | 扩展函数在同包不同文件，需要显式 import | `import dev.campushub.core.net.map` |
| `Unresolved reference 'Column'`（`@Composable Column.() -> Unit`） | `Column` 是函数不是类型 | 用 `ColumnScope` |
| `MissingFieldException: goodsId` | 把信封 `{code,msg,data}` 直接当 DTO 解 | 先剥外壳再解 `data`（见 `PangDtoTest.decodeData`） |
| `coerceInputValues` 对 `0/1 → Boolean` 无效 | kotlinx.serialization 的已知限制 | 自定义 `LenientBoolean` serializer |

### 2.2 如果 Gradle 下载慢

`gradle.properties` 里可以加镜像（默认没加，交给使用者自己决定）：

```properties
# systemProp.https.proxyHost=127.0.0.1
# systemProp.https.proxyPort=7897
```

## 3. 运行与调试

### 3.1 装到真机

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -s CampusHub:D
```

本项目**所有日志走统一入口** `core/net/HttpLog.kt`，默认脱敏（token / 手机号 / 设备号中间打码）。
调试时打开 `BuildConfig.DEBUG_HTTP_LOG` 可看完整请求，**但 release 构建会强制关闭**。

### 3.2 无账号时的开发方式

三个 feature 都提供 `FakeRepository`（`src/debug/`），可脱离真实账号跑通 UI：

```bash
./gradlew :app:assembleDebug -PuseFakeData=true
```

假数据覆盖：空闲 / 忙碌 / 故障 / 离线 / 支付失败 / BLE 连接超时。

### 3.3 抓包（仅调试）

三家的 `network_security_config` 情况不同：

| App | 只信系统证书 | 调试方式 |
|---|---|---|
| U净 | 否 | 直接装用户证书即可 |
| 慧生活798 | 否 | 同上 |
| 胖乖 | **是** | 需要改包追加 `<certificates src="user"/>` 再重签，或用 Root + 移证书到系统 |

> 本项目本身不做 SSL Pinning，**自建客户端不受影响**，抓包只用于协议调研。

## 4. 工程结构

```
campus-hub/
├── app/                     壳、导航、首页
├── core/
│   ├── net/                 OkHttp 配置、错误模型、脱敏日志
│   ├── secure/              Keystore AES-GCM
│   ├── scan/                CameraX + ML Kit + 归属判断
│   ├── ble/                 BLE 扫描/连接/分帧写入
│   └── ui/                  设计系统
├── feature/
│   ├── ujing/               洗衣机
│   ├── hui798/              饮水机
│   └── pangguai/            吹风机
└── docs/
```

### 4.1 依赖规则

```
app      → feature:* → core:*
feature  ×  feature        （禁止互相依赖）
core     ×  core 循环依赖   （禁止）
```

用 `./gradlew :feature:ujing:dependencies` 自查。

### 4.2 新增一个运营商的步骤

1. `feature/<name>/` 建模块，`build.gradle.kts` 依赖 `:core:net`、`:core:secure`、`:core:ui`
2. `data/Api.kt` 定义接口
3. 若需签名：`data/SigningInterceptor.kt`
4. `data/TokenStore.kt` 用 `core:secure`
5. `domain/Repository.kt` 把 Dto 映射成共享的 `CampusDevice`
6. `ui/` 写 Screen + ViewModel
7. 在 `app/Navigation.kt` 注册路由
8. 在 `core:scan/QrRouter.kt` 加域名匹配
9. `docs/protocol/<name>.md` 补文档

## 5. 代码规范

### 5.1 通用

- Kotlin 官方风格；`ktlint` 在 CI 跑，提交前建议装 IDE 插件。
- 不用 `!!`；不用通配 import。
- public API 必须写 KDoc；内部实现靠命名清晰即可。
- **注释解释"为什么"，不解释"是什么"**。

### 5.2 网络层约定

```kotlin
// 所有请求结果统一成这个
sealed interface ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>
    data class ApiError(val code: Int, val message: String) : ApiResult<Nothing>
    data class NetError(val cause: Throwable) : ApiResult<Nothing>
}
```

- 三家的 `code` 语义不同，**必须在各自 feature 内映射**，不要把原始 code 泄漏到 UI。
- 轮询用 `flow { while(true) { emit(...); delay(...) } }`，不要用 `Timer`。

### 5.3 安全红线

- token **只能**存在 `core:secure` 的 Keystore 加密区。
- 禁止 `Log.d(token)`；`HttpLog` 已内置脱敏，绕过它写日志需 code review。
- 禁止把手机号、设备号、订单号写进崩溃上报。
- `local.properties` 已在 `.gitignore`，**不要提交**。

### 5.4 提交信息

```
<type>(<scope>): <subject>

type: feat | fix | docs | refactor | test | chore
scope: ujing | hui798 | pangguai | core | ui | docs
```

例：

```
feat(pangguai): 实现 scan/v2 签名与设备详情
fix(ujing): 修正 stores/near 的纬度参数名 lont
docs(protocol): 补充 BLE 分包未验证项
```

## 6. 测试

| 层 | 方式 |
|---|---|
| 签名算法 | 纯 JVM 单测，用固定输入对固定输出（已抓到真实样本） |
| Dto 解析 | 单测，用真实响应样本（放 `src/test/resources/fixtures/`） |
| Repository | 单测 + MockWebServer |
| UI | Compose UI Test（跑 fake 数据） |
| BLE | **只能真机**，写手工测试清单 |

```bash
./gradlew test                       # 所有单测
./gradlew :app:connectedDebugAndroidTest   # 设备上的 UI 测试
```

### 6.1 现有测试

| 模块 | 测试 | 覆盖 |
|---|---|---|
| `core:scan` | `QrRouterTest`（12） | 三张**实拍二维码**的路由与字段提取 |
| `feature:pangguai` | `PangSignerTest`（10） | 签名拼接规则、固定向量（与 Node 参考实现对拍） |
| `feature:pangguai` | `PangDtoTest`（11） | 用**实测真实响应**做样本，含异常字段容错 |

跑单个：

```bash
./gradlew :feature:pangguai:testDebugUnitTest --tests '*PangSignerTest'
```

### 6.2 协议验证脚本

不装 App 也能验证签名是否还对：

```bash
node scripts/verify-pang.cjs
# 带登录态：
PANG_TOKEN=xxx node scripts/verify-pang.cjs
```

这个脚本和 Kotlin 实现是**同一套拼接规则**的两份独立实现，
两边都能过才说明协议理解没跑偏。签名错时服务端只会回"版本过低"，
光看 App 日志分不清原因。

## 7. 发布

### 7.1 签名策略（重要）

本项目**在仓库里放了一把共享密钥** `signing/campus-hub-shared.jks`，
目的是让所有人打出来的 APK 签名一致、能互相**覆盖安装**。

Android 的规则是：只有「同包名 + 同签名证书」才允许覆盖安装。
如果每人自己生成密钥，那么装 A 的包之前必须先卸载 B 的包 —— 数据全丢。

优先级（构建脚本自动判断）：

| 顺序 | 来源 | 用途 |
|---|---|---|
| 1 | `keystore.properties`（不入库） | 想正式发布时用自己的私有密钥 |
| 2 | `signing/campus-hub-shared.jks`（入库） | 默认，协作者与 CI 都用它 |
| 3 | 都没有 | 产出 unsigned 包，仅能分析不能安装 |

⚠️ **共享密钥意味着任何能看到仓库的人都能签出「你手机认可的合法更新」**。
个人自用/小范围分发没问题，但**绝不能上架应用商店**。
完整安全边界与更换方法见 [signing/README.md](../signing/README.md)。

### 7.2 版本号

`versionCode` 由 **git 提交数** 推导（`1000 + commitCount`），保证新构建能覆盖旧构建。
从旧 commit 构建出来的包版本号更小，覆盖不了新包 —— 这是预期行为。

需要强制指定时：

```bash
./gradlew :app:assembleRelease -PversionCodeOverride=12345
```

`versionName`（如 `0.1.0`）需手动在 `app/build.gradle.kts` 里改。

### 7.3 打包

```bash
./gradlew :app:assembleRelease
# app/build/outputs/apk/release/app-release.apk（已签名）
```

R8 默认开启。三家的 Dto 需要 `@Serializable`，kotlinx.serialization 会自动保留，
但 Retrofit 接口的泛型需要保留签名——`proguard-rules.pro` 里已配好。

### 7.4 覆盖安装

debug 与 release **同包名、同签名**，可以直接互相覆盖：

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

若要并行安装两个版本方便对比，把 `app/build.gradle.kts` 里
`applicationIdSuffix = ".debug"` 打开即可（包名变成 `dev.campushub.debug`）。

### 7.5 体积

目标 ≤ 25 MB。控制手段：
- 不打包中文字体
- ML Kit 用 bundled 版本（~3 MB），不用 unbundled（要下 Google Play 服务）
- `resConfigs("zh", "en")`
- 不开 `android.enableR8.fullMode=false`

## 8. CI

`.github/workflows/build.yml`：

- push / PR 到 `main`：`ktlint` + `test` + `assembleDebug`
- tag `v*`：`assembleRelease` 并上传 artifact（不含签名密钥）

CI 里不跑真机测试，BLE 相关靠人工。

## 9. 常见问题

**Q: `gradlew` 报找不到 SDK**
检查 `local.properties` 的 `sdk.dir`，Windows 路径要转义反斜杠或改用正斜杠。

**Q: 扫码页黑屏**
模拟器没有相机。用 `-PuseFakeData=true` 跑 UI，或从相册选图（已支持）。

**Q: BLE 连不上**
- 确认系统蓝牙已开、已授予 `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT`（Android 12+ 需要 `neverForLocation` 之外的权限）
- U净部分机型首连返回 `status=62`，代码里已做 400ms 重试
- 确认手机靠近机器（3 米内）

**Q: 登录后马上掉线**
胖乖是单 token 制，检查是否同时开了官方 App。见 `docs/protocol/pang-guai.md` §6.2。

**Q: 点登录直接闪退**
历史原因：Android 13 起 Keystore 禁止调用方自带 IV，
`Cipher.init(ENCRYPT_MODE, key, GCMParameterSpec(iv))` 会抛
`InvalidAlgorithmParameterException: Caller-provided IV not permitted`。
已修复：加密时不给 IV，用 `cipher.iv` 取回；解密时才传 IV。

不登录也能验证存储层：

```bash
adb shell am start -n dev.campushub/.MainActivity --ez selftest true
adb logcat -s CampusHub:I     # 期望看到「存储自检通过」
```

**Q: 接口返回"版本过低"**
胖乖的签名失败伪装。检查 `token` 为空时是否漏了省略 `&token=`。见 §3.3。

## 10. 真机测试（instrumented）

有些问题只在真机上出现（Keystore、Camera、BLE），JVM 单测覆盖不到：

```bash
./gradlew :core:secure:connectedDebugAndroidTest
```

需要 SDK 里有 `platform-tools/adb`。如果本机 SDK 没装 platform-tools，
把任意可用的 adb 拷进去即可（Gradle 只认 `$ANDROID_HOME/platform-tools/adb`）：

```bash
mkdir -p "$ANDROID_HOME/platform-tools"
cp /path/to/adb /path/to/AdbWinApi.dll /path/to/AdbWinUsbApi.dll "$ANDROID_HOME/platform-tools/"
```

**小米/红米注意**：安装测试包时会弹「USB 安装」确认框，
设备需解锁并在屏幕上点允许，否则报 `INSTALL_FAILED_USER_RESTRICTED`。
