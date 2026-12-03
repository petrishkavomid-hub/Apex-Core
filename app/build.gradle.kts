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
        val runNum = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = runNum
        versionName = "5.0.$runNum"
        val tgTok = System.getenv("TG_BOT_TOKEN") ?: ""
        val groqKey = System.getenv("GROQ_KEY") ?: ""
        val visionKey = System.getenv("VISION_KEY") ?: ""
        buildConfigField("int", "BUILD_NUM", "$runNum")
        buildConfigField("String", "TG_BOT_TOKEN", "\"$tgTok\"")
        buildConfigField("String", "GROQ_KEY", "\"$groqKey\"")
        buildConfigField("String", "VISION_KEY", "\"$visionKey\"")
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
