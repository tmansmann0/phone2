import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "hrln.interactive.phone2.launcher"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "app.androidlab.phone2"
        minSdk = 31
        targetSdk = 36
        // Release tags are v<versionName> (scripts/release.sh); versionCode follows it, so 1.2.3 is 10203
        versionName = "0.3.1"
        versionCode = versionName!!.split(".").map(String::toInt).let { v ->
            v.getOrElse(0) { 0 } * 10000 + v.getOrElse(1) { 0 } * 100 + v.getOrElse(2) { 0 }
        }
    }

    // Release signing (docs/signing.md): your own key, from keystore.properties at the repo root (not
    // committed; see keystore.properties.example) or PHONE2_KEYSTORE* environment variables. The
    // password comes from there or, failing that, the macOS Keychain item "phone2-release-keystore".
    // Without a keystore, release builds come out unsigned and scripts/release.sh refuses to publish.
    val keystore = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
    }
    fun signing(key: String, env: String): String? = keystore.getProperty(key) ?: System.getenv(env)
    val storeFilePath = signing("storeFile", "PHONE2_KEYSTORE")
    if (storeFilePath != null) {
        val keychainPassword by lazy {
            runCatching {
                providers.exec {
                    commandLine("security", "find-generic-password", "-s", "phone2-release-keystore", "-w")
                    isIgnoreExitValue = true
                }.standardOutput.asText.get().trim().ifEmpty { null }
            }.getOrNull()
        }
        signingConfigs.create("release") {
            storeFile = rootProject.file(storeFilePath)
            storePassword = signing("storePassword", "PHONE2_KEYSTORE_PASSWORD") ?: keychainPassword
            keyAlias = signing("keyAlias", "PHONE2_KEY_ALIAS") ?: "phone2"
            keyPassword = signing("keyPassword", "PHONE2_KEY_PASSWORD") ?: storePassword
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
