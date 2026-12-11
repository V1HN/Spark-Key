plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.vihan.commandwrite"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vihan.commandwrite"
        minSdk = 26
        targetSdk = 34
        versionCode = 30
        versionName = "3.12"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
