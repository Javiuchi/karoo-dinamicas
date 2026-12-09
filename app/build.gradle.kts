import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Firma: si el repositorio tiene los secretos KEYSTORE_BASE64 / KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD,
// el APK de release se firma con esa clave (recomendado: así las actualizaciones se instalan encima).
// Si no, se firma con la clave de depuración del equipo que compila.
val keystoreB64: String? = System.getenv("KEYSTORE_BASE64")?.takeIf { it.isNotBlank() }

android {
    namespace = "es.dinamicas.karoo"
    compileSdk = 34

    defaultConfig {
        applicationId = "es.dinamicas.karoo"
        minSdk = 26
        // Igual que otras extensiones de Karoo que se instalan por carga lateral.
        targetSdk = 34
        versionCode = 1 + (System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 0)
        versionName = System.getenv("RELEASE_VERSION") ?: "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreB64 != null) {
            create("release") {
                val file = File.createTempFile("dinamicas", ".jks")
                file.writeBytes(Base64.getDecoder().decode(keystoreB64))
                storeFile = file
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystoreB64 != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
    lint {
        // Se distribuye por carga lateral, no por Google Play.
        disable += "ExpiredTargetSdkVersion"
        abortOnError = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("io.hammerhead:karoo-ext:1.1.9")
    // Librería ANT de Dynastream (la misma que usan KPower y Ki2) para abrir un canal ANT+ propio.
    implementation(files("libs/android_antlib_4-16-0.aar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.jakewharton.timber:timber:5.0.1")
    testImplementation("junit:junit:4.13.2")
}
