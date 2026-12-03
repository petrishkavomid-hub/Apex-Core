plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.apex.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.apex.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "5.0"
        val tgTok = System.getenv("TG_BOT_TOKEN") ?: ""
        val groqKey = System.getenv("GROQ_KEY") ?: ""
        buildConfigField("String", "TG_BOT_TOKEN", "\"$tgTok\"")
        buildConfigField("String", "GROQ_KEY", "\"$groqKey\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
}
