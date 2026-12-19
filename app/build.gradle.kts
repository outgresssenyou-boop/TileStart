import java.util.Base64
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Fixed debug signing key, embedded as Base64 text so it can live in
// this (private) repo without a binary keystore file. CI runners
// generate a fresh debug key per build otherwise, which forced an
// uninstall before every update and reset the tile layout. This is
// a throwaway debug key (alias/password "tilestart"); it protects
// nothing and must never be used for a release build.
val debugKeystoreBase64 =
        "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"
val debugKeystoreFile =
    layout.buildDirectory.file("tilestart-debug.jks").get().asFile
debugKeystoreFile.parentFile.mkdirs()
debugKeystoreFile.writeBytes(
    Base64.getDecoder().decode(debugKeystoreBase64)
)

android {
    namespace = "app.tilestart"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "app.tilestart"
        minSdk = 30
        targetSdk = 37
        versionCode = 100
        versionName = "1.0.0"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = debugKeystoreFile
            storePassword = "tilestart"
            keyAlias = "tilestart"
            keyPassword = "tilestart"
        }
        // Release signing for the Solana dApp Store. The keystore and
        // passwords come from the environment (GitHub Actions secrets)
        // and are never committed. Without them the release build is
        // left unsigned on purpose, so a debug-signed APK can never
        // be submitted by mistake.
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            if (!System.getenv("KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.haze)
    implementation(libs.haze.blur)
}
