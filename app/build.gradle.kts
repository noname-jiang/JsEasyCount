import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// 发布签名：私钥与口令不随仓库发布（.gitignore 已排除 keystore/ 与 keystore.properties），
// 本地存在证书时用正式签名，缺失时退回 debug 签名，保证 clone 下来仍能编译出包。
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
    namespace = "com.jseasycount"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.jseasycount"
        minSdk = 26
        targetSdk = 37
        versionCode = 6
        versionName = "1.4.0"

        // Room 生成代码需要显式声明 schema 目录，否则编译期会告警
        javaCompileOptions {
            annotationProcessorOptions {
                arguments["room.schemaLocation"] = "$projectDir/schemas"
                arguments["room.incremental"] = "true"
            }
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseKeyFile
                storePassword = keystoreProps.getProperty("storePassword", "")
                keyAlias = keystoreProps.getProperty("keyAlias", "jseasycount")
                keyPassword = keystoreProps.getProperty("keyPassword", "")
                // 只开 v2/v3：minSdk 26 起系统都支持，v1 的 META-INF 清单会白占约 80KB
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // 本地有正式证书时，开发包也用正式签名：能直接覆盖安装到已装正式包的手机上，
            // 账本数据不用清，同时保留 debuggable（attach、logcat 过滤、run-as 都能用）。
            // 纯 clone 环境没有私钥，退回默认 debug 签名。
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        release {
            // 有正式证书就用正式签名；纯 clone 环境（无私钥）退回 debug 签名，仍可安装自测
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
    }

    // 界面只有中英两套文案，其余语言的库字符串不必进包（resources.arsc 是包体第二大块）
    androidResources {
        localeFilters += listOf("en", "zh")
    }

    // 发布包不跑 lintVital：AGP 9 + Gradle 9 的配置缓存与 lint 任务存在兼容问题，
    // 静态检查改由 `./gradlew lint` 单独执行。
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += setOf("META-INF/*.kotlin_module")
        }
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel)

    implementation(libs.room.runtime)
    annotationProcessor(libs.room.compiler)

    // 纯 JVM 单元测试：金额、账期、表达式、CSV 解析等无 Android 依赖的核心逻辑
    testImplementation(libs.junit)
}
