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

    // Imzo kaliti: repoda faqat shifrlangan holda turadi (signing/release.jks.enc).
    // GitHub Actions uni SIGNING_PASSWORD maxfiy sozlamasi bilan ochadi. Parolsiz APK yig'ilmaydi.
    val ksPath = System.getenv("NURSOAT_KEYSTORE") ?: ""
    val ksPass = System.getenv("NURSOAT_KEYSTORE_PASS") ?: ""
    signingConfigs {
        create("nursoat") {
            if (ksPath.isNotEmpty()) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = "nursoat"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (ksPath.isNotEmpty()) signingConfig = signingConfigs.getByName("nursoat")
        }
        release {
            isMinifyEnabled = false
            if (ksPath.isNotEmpty()) signingConfig = signingConfigs.getByName("nursoat")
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
