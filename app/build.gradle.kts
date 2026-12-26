plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.com.clashcoachai"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.clashcoachai"
        minSdk = 26
        targetSdk = 35
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 19
        versionName = "0.7.1"
    }

    signingConfigs {
        create("permanent") {
            storeFile = file(System.getProperty("user.home") + "/.android/clashcoach.jks")
            storePassword = System.getenv("CLASHCOACH_SIGN_PASSWORD")
            keyAlias = "clashcoach"
            keyPassword = System.getenv("CLASHCOACH_SIGN_PASSWORD")
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("permanent")
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.0")
}
