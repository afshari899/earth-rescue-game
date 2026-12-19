plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
val hasPrivateReleaseKey = !releaseKeystorePath.isNullOrBlank()

android {
    namespace = "com.earthrescue.game"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.earthrescue.game"
        minSdk = 24
        targetSdk = 35
        versionCode = 10
        versionName = "1.7.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }

    signingConfigs {
        create("privateRelease") {
            if (hasPrivateReleaseKey) {
                storeFile = file(releaseKeystorePath!!)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Uses the publisher's private key when GitHub Actions secrets are configured.
            // Falls back to debug signing for CI testing only.
            signingConfig = if (hasPrivateReleaseKey) {
                signingConfigs.getByName("privateRelease")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
}
