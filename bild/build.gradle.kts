plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Zusatz-App "VersteckVideo Bild": eigenes Symbol in Android Auto, zeigt das Video im Stand.
android {
    namespace = "de.nico.versteckvideo.bild"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.nico.versteckvideo.bild"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("fest") {
            storeFile = rootProject.extra["signingFile"] as File
            storePassword = "versteck123"
            keyAlias = "versteckvideo"
            keyPassword = "versteck123"
            storeType = "PKCS12"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fest")
        }
        release {
            isMinifyEnabled = false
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
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.car.app:app-projected:1.4.0")
}
