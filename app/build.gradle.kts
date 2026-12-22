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
        versionCode = 15
        versionName = "0.5.3"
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
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.0")
}
