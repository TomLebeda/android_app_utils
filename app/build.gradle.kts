plugins {
    id("com.android.application")
}

android {
    namespace = "app.autorotate"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.autorotate"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Personal sideloaded app: sign the release build with the local debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}
