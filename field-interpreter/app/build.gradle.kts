plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val verCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val stableKey = file("stable.keystore")
// 키 파일만 있고 비밀번호가 없으면 디버그 키로 서명한다.
val stable = stableKey.exists() && !System.getenv("SIGNING_STORE_PASSWORD").isNullOrEmpty()

android {
    namespace = "kr.sbkwon.fieldtalk"
    compileSdk = 35

    defaultConfig {
        applicationId = "kr.sbkwon.fieldtalk"
        minSdk = 26
        targetSdk = 35
        versionCode = verCode
        versionName = "0.2.$verCode"
        // 음성 SDK의 네이티브 파일이 커서 실제 휴대폰용만 넣는다.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (stable) create("stable") {
            storeFile = stableKey
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")?.ifEmpty { null } ?: "lingo"
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")?.ifEmpty { null } ?: System.getenv("SIGNING_STORE_PASSWORD")
            storeType = "PKCS12"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (stable) "stable" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs {
            useLegacyPackaging = true // 압축해서 넣어 내려받는 크기를 줄인다
            excludes += "**/libMicrosoft.CognitiveServices.Speech.extension.kws*.so" // 호출어 인식은 쓰지 않는다
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.microsoft.cognitiveservices.speech:client-sdk:1.53.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
