import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.forge.gym"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.forge.gym"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
        versionName = "3.4." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // Llave fija para las compilaciones de prueba: así cada APK nueva se instala encima de la anterior sin perder datos
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    // Firma para Google Play: define las variables de entorno o el archivo keystore.properties (ver PUBLICAR_EN_GOOGLE_PLAY.md)
    val ksFile = rootProject.file("keystore.properties")
    val ks = Properties().apply { if (ksFile.exists()) ksFile.inputStream().use { load(it) } }
    val storePath = System.getenv("FORGE_KEYSTORE") ?: ks.getProperty("storeFile")
    if (storePath != null) {
        signingConfigs {
            create("release") {
                storeFile = file(storePath)
                storePassword = System.getenv("FORGE_KEYSTORE_PASSWORD") ?: ks.getProperty("storePassword")
                keyAlias = System.getenv("FORGE_KEY_ALIAS") ?: ks.getProperty("keyAlias")
                keyPassword = System.getenv("FORGE_KEY_PASSWORD") ?: ks.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (storePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
