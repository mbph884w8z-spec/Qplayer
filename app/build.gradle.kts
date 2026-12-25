import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreProps = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.quarkbox.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.quarkbox.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 73
        versionName = "3.4.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            val ksPath = keystoreProps.getProperty("storeFile")
                ?: System.getenv("QUARKBOX_KEYSTORE_PATH")
            val ksStorePass = keystoreProps.getProperty("storePassword")
                ?: System.getenv("QUARKBOX_STORE_PASSWORD")
            val ksAlias = keystoreProps.getProperty("keyAlias")
                ?: System.getenv("QUARKBOX_KEY_ALIAS")
            val ksKeyPass = keystoreProps.getProperty("keyPassword")
                ?: System.getenv("QUARKBOX_KEY_PASSWORD")
            if (!ksPath.isNullOrBlank() && !ksStorePass.isNullOrBlank() && !ksAlias.isNullOrBlank() && !ksKeyPass.isNullOrBlank()) {
                val ks = rootProject.file(ksPath)
                if (ks.exists()) {
                    storeFile = ks
                    storePassword = ksStorePass
                    keyAlias = ksAlias
                    keyPassword = ksKeyPass
                    enableV1Signing = true
                    enableV2Signing = true
                    enableV3Signing = true
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val relSigning = signingConfigs.findByName("release")
            if (relSigning?.storeFile != null) {
                signingConfig = relSigning
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    val composeBom = platform("androidx.compose:compose-bom:2025.09.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Liquid Glass（液态玻璃）：真实背景采样 + 折射 + 色散 + 高光
    // H11：dev.chrisbanes.haze 死依赖已移除（打包未使用，GlassSurface 分档统一走 Kyant backdrop / 参数版玻璃）
    implementation("io.github.kyant0:backdrop:1.0.6")

    // Media3 (ExoPlayer) + HLS + OkHttp custom header DataSource
    val media3Version = "1.5.0"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-datasource-okhttp:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    // Jellyfin prebuilt FFmpeg software audio decoder (DTS / DTS-HD / TrueHD / AC-3 / E-AC-3 / FLAC / ALAC)
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")

    // Networking, Coroutines, Image loading, QR code generation
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // 射手网字幕压缩包 RAR 解压（zip 用 JDK 自带）
    implementation("com.github.junrar:junrar:7.5.5")

    // Round 2c PoC: SMB2/3 client (Apache-2.0 ONLY; no jcifs-ng / GPL / LGPL)
    implementation("com.hierynomus:smbj:0.15.0")

    // Unit tests
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
