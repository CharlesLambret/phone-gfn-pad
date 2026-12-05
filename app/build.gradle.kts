plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "fr.charles.gfnpad"
    compileSdk = 34

    defaultConfig {
        applicationId = "fr.charles.gfnpad"
        minSdk = 28 // BluetoothHidDevice (téléphone = manette Bluetooth) existe depuis Android 9
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // Clé fixe (versionnée) : les mises à jour s'installent par-dessus l'ancienne version.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
// Aucune dépendance : uniquement le SDK Android.
