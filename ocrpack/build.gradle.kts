import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// 与主包用同一把签名：客户端的 signature 权限校验、服务端的调用方签名校验都靠它成立
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val releaseKeyFile = rootProject.file(
    keystoreProps.getProperty("storeFile", "keystore/jseasy-release.jks")
)
val hasReleaseKey = releaseKeyFile.exists()

android {
    namespace = "com.jseasycount.ocrpack"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // 独立包名：主包用 PackageManager 查它、按需下载安装、随时卸载
        applicationId = "com.jseasycount.ocr"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseKeyFile
                storePassword = keystoreProps.getProperty("storePassword", "")
                keyAlias = keystoreProps.getProperty("keyAlias", "jseasycount")
                keyPassword = keystoreProps.getProperty("keyPassword", "")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        release {
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            // ML Kit 靠反射/资源加载模型，不开 R8：资源包只下载一次，省这几百 KB不值当
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
    }

    // 按 CPU 架构拆包：谁下载谁只下自己那份，arm64 约 14MB，v7a 约 10MB
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        resources {
            excludes += setOf("META-INF/*.kotlin_module")
        }
    }
}

dependencies {
    implementation(libs.mlkit.text.chinese)
}
