plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.tvhome.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.tvhome.launcher"
        // Fire OS 7 = API 28, Fire OS 8 = API 30. 26 keeps older sticks working too.
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "0.3.3"
    }

    // Updates only install over the old app if every build is signed with the
    // same key. CI passes a fixed keystore via HOMEBASE_KEYSTORE / _PASSWORD
    // (from repo secrets). Without them we fall back to this machine's debug key.
    val keystorePath = System.getenv("HOMEBASE_KEYSTORE")
    val keystorePassword = System.getenv("HOMEBASE_KEYSTORE_PASSWORD")
    signingConfigs {
        if (keystorePath != null && keystorePassword != null) {
            create("homebase") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "homebase"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("homebase") ?: signingConfigs.getByName("debug")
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

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
