import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.campushub"
    compileSdk = 36
    // 显式指定，否则 AGP 会去找自带的默认版本（34.0.0）并触发下载/许可检查
    buildToolsVersion = "35.0.0"

    // ------------------------------------------------------------------
    // 签名
    //
    // 目标：所有人（协作者、CI、你自己）打出来的 APK 签名一致，能互相覆盖安装。
    //
    // 优先级：
    //   1. keystore.properties（私有密钥，不入库）—— 想正式发布时用它
    //   2. signing/campus-hub-shared.jks（仓库内共享密钥）—— 默认
    //
    // 为什么要有共享密钥：Android 只允许「同包名 + 同证书」覆盖安装。
    // 各人自己生成密钥的话，装你的包必须先卸载我的，数据全丢。
    // 安全边界见 signing/README.md。
    // ------------------------------------------------------------------
    val privatePropsFile = rootProject.file("keystore.properties")
    val sharedKeyFile = rootProject.file("signing/campus-hub-shared.jks")

    val signingValues: Map<String, String>? = when {
        privatePropsFile.exists() -> {
            val p = Properties()
            privatePropsFile.inputStream().use { p.load(it) }
            mapOf(
                "storeFile" to p.getProperty("storeFile"),
                "storePassword" to p.getProperty("storePassword"),
                "keyAlias" to p.getProperty("keyAlias"),
                "keyPassword" to p.getProperty("keyPassword"),
            )
        }
        sharedKeyFile.exists() -> mapOf(
            "storeFile" to sharedKeyFile.absolutePath,
            "storePassword" to "campushub-shared",
            "keyAlias" to "campushub",
            "keyPassword" to "campushub-shared",
        )
        else -> null
    }

    // versionCode 用 git 提交数推导，保证「新构建一定能覆盖旧构建」。
    // 协作者从旧 commit 构建时版本号较小，覆盖不了新包 —— 这是对的。
    val gitCommitCount: Int = runCatching {
        val proc = providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
        }
        proc.standardOutput.asText.get().trim().toInt()
    }.getOrDefault(1)
    // 可在命令行覆盖：./gradlew assembleRelease -PversionCodeOverride=12345
    val computedVersionCode =
        (findProperty("versionCodeOverride") as String?)?.toIntOrNull() ?: (1000 + gitCommitCount)

    signingConfigs {
        if (signingValues != null) {
            create("shared") {
                // 相对仓库根目录解析，避免 file() 默认相对 app/ 模块
                storeFile = rootProject.file(signingValues.getValue("storeFile"))
                storePassword = signingValues.getValue("storePassword")
                keyAlias = signingValues.getValue("keyAlias")
                keyPassword = signingValues.getValue("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "dev.campushub"
        minSdk = 26
        targetSdk = 36
        versionCode = computedVersionCode
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // 不设 applicationIdSuffix：debug 与 release 共用同一包名，
            // 这样谁的包都能覆盖谁的。要并行安装时再打开下一行。
            // applicationIdSuffix = ".debug"
            if (signingValues != null) {
                signingConfig = signingConfigs.getByName("shared")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingValues != null) {
                signingConfig = signingConfigs.getByName("shared")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:net"))
    implementation(project(":core:secure"))
    implementation(project(":core:ui"))
    implementation(project(":core:scan"))
    implementation(project(":feature:pangguai"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    // 扫码：CameraX + ML Kit（bundled，不依赖 Google Play 服务）
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.accompanist:accompanist-permissions:0.36.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
