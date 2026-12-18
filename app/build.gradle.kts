plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.apex.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.apex.assistant"
        minSdk = 24
        targetSdk = 34
        val bNum = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1
        versionCode = bNum
        versionName = "5.0.$bNum"
        buildConfigField("int", "BUILD_NUM", "$bNum")
        buildConfigField("String", "TG_BOT_TOKEN", "\"${System.getenv("TG_BOT_TOKEN") ?: ""}\"")
        buildConfigField("String", "GROQ_KEY", "\"${System.getenv("GROQ_KEY") ?: ""}\"")
        buildConfigField("String", "VISION_KEY", "\"${System.getenv("VISION_KEY") ?: ""}\"")
        buildConfigField("String", "HF_TOKEN", "\"${System.getenv("HF_TOKEN") ?: ""}\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        create("release") {
            storeFile = file("apex_sign.jks")
            storePassword = "apex_password_50"
            keyAlias = "apex_key"
            keyPassword = "apex_password_50"
        }
    }

    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("release") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47")
}
