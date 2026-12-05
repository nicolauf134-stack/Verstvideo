plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.nico.versteckvideo"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.nico.versteckvideo"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "3.0"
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
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    // Video-Player + Mediensitzung (Android Auto Medien-App, Lenkradtasten)
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    // Android Auto Car App Library (Bildschirm im Auto + Tacho-Geschwindigkeit)
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.car.app:app-projected:1.4.0")
}

// Die Zusatz-App "VersteckVideo Bild" wird mitgebaut und in die Haupt-App gepackt,
// damit sie sich am Handy mit einem Tipp installieren lässt.
val bildAssetsDir: File = layout.buildDirectory.dir("generated/bildAssets").get().asFile
val copyBildApk = tasks.register<Copy>("copyBildApk") {
    dependsOn(":bild:assembleDebug")
    from(rootProject.file("bild/build/outputs/apk/debug/bild-debug.apk"))
    into(bildAssetsDir)
    rename { "bild.apk" }
}
android.sourceSets.getByName("main").assets.srcDir(bildAssetsDir)
tasks.configureEach {
    if (name == "preBuild") dependsOn(copyBildApk)
}
