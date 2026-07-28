import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// 从 version.properties 读取版本号
val versionPropsFile = file("version.properties")
val versionProps = Properties()
if (versionPropsFile.exists()) {
    versionProps.load(versionPropsFile.inputStream())
}
val appVersionCode = versionProps.getProperty("versionCode")?.toIntOrNull() ?: 1
val appVersionName = versionProps.getProperty("versionName") ?: "1.0"

android {
    namespace = "com.sojourners.xiangqi"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sojourners.xiangqi"
        minSdk = 26
        targetSdk = 28
        versionCode = appVersionCode
        versionName = appVersionName

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // 签名配置
    signingConfigs {
        create("release") {
            storeFile = file("xiangqi.keystore")
            storePassword = "xiangqi123"
            keyAlias = "xiangqi"
            keyPassword = "xiangqi123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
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
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    lint {
        // targetSdk=28 是必须的（引擎兼容性），禁用Google Play的版本检查
        disable += "ExpiredTargetSdkVersion"
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.savedstate.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.exifinterface)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.coroutines.core)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.coil.gif)  // GIF 动态背景支持

    // 云引擎: OkHttp WebSocket
    implementation(libs.okhttp)

    // 二维码生成: ZXing
    implementation("com.google.zxing:core:3.5.3")

    // 棋盘扫描: ONNX Runtime 推理 (模型在 assets/models/xiangqi/)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // 压缩包解压：7-Zip JNI（支持 ZIP/RAR4/RAR5/7z 等所有格式）
    implementation("com.sorrowblue.sevenzipjbinding:7-Zip-JBinding-4Android:16.02-2.4")

    // OCR文字识别：Google ML Kit 中文识别（纯Java，稳定无崩溃，免费可商用）
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")

    // Room (for database access in LinkService)
    implementation(libs.room.runtime)

    // DocumentFile + SAF（用于无权限浏览本地棋谱文件）
    implementation("androidx.documentfile:documentfile:1.0.1")
}

// 每次 assemble 前版本号自动加1（编译开始前更新，APK使用新版本号）
tasks.register("incrementVersion") {
    doLast {
        val nextCode = appVersionCode + 1
        val nextName = "1.$nextCode"
        versionProps.setProperty("versionCode", nextCode.toString())
        versionProps.setProperty("versionName", nextName)
        versionProps.store(versionPropsFile.writer(), null)
        println("版本号已更新: $appVersionCode -> $nextCode, $appVersionName -> $nextName")
    }
}

tasks.matching { it.name == "assembleDebug" || it.name == "assembleRelease" }.configureEach {
    dependsOn("incrementVersion")
}
