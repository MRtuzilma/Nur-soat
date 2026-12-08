plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "uz.nursoat"
    compileSdk = 34

    defaultConfig {
        applicationId = "uz.nursoat"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // Doimiy imzo: yangi versiya eskisining ustidan o'rnatiladi.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    // Avto Launcher uchun mustaqil modul — kompilyatsiya tekshiruvi uchun shu yerda ham yig'iladi
    sourceSets["main"].java.srcDir("../modules/obhavo-ovoz")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

