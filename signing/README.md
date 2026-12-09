# 共享签名密钥（故意提交到仓库）

这个 `.jks` 是**公共的、公开的**，目的只有一个：
让所有协作者、以及 CI 打出来的 APK **签名一致**，从而能互相覆盖安装。

## 为什么公开

Android 只允许「同包名 + 同签名证书」的 APK 覆盖安装。
如果每人用自己的 keystore，那么：
- 你装的版本我装不上，必须先卸载（数据全丢）
- CI 出的包和本地包也互相覆盖不了

所以这个项目选择：**仓库内放一把共享密钥**。

## 由此带来的安全边界（务必理解）

⚠️ **任何能看到这个仓库的人，都能签出「你的手机认可为合法更新」的 APK。**

具体风险：

| 场景 | 是否有风险 |
|---|---|
| 朋友自己装、自己用 | 无风险，这正是我们要的 |
| 上架 Google Play / 应用商店 | ❌ **绝对不行**，商店要求私有密钥 |
| 涉及支付、账号密码等高价值数据 | ⚠️ 需评估，共享密钥是弱信任模型 |
| 有人恶意仿冒发版 | ⚠️ 可能，靠用户自行确认下载来源 |

**如果你要正式发布**：换掉这把钥匙，用你自己的私有 keystore，
新建 `keystore.properties` 指向它（构建脚本会优先使用私有配置）。
换了以后所有人必须卸载重装一次，且从此只有你能发更新。

## 凭据

```
文件        signing/campus-hub-shared.jks
storePass   campushub-shared
keyAlias    campushub
keyPass     campushub-shared
```

（密码写在这里是必然的：CI 和协作者都需要用它签名，藏不住。）

## 怎么换成私有密钥

1. 生成自己的 keystore，放到仓库外
2. 在仓库根目录建 `keystore.properties`（已在 .gitignore）：

```properties
storeFile=/绝对路径/my-private.jks
storePassword=***
keyAlias=***
keyPassword=***
```

3. 重新构建。脚本检测到 `keystore.properties` 就优先用它，
   并且**不再**使用共享密钥。

此时你发的包别人覆盖不了（因为签名不同），这是正确行为。
