import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Wersja: w GitHub Actions numer przebiegu (rośnie z każdym pushem), lokalnie 1 / „dev”.
val ciRun: Int? = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

// Klucz wydań: tylko z sekretów CI (zmienne środowiskowe), nigdy z repo.
val releaseKeystore: String? = System.getenv("PROSTO_KEYSTORE")?.takeIf { it.isNotBlank() }

android {
    namespace = "pl.prosto.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.prosto.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = ciRun ?: 1
        versionName = if (ciRun != null) "1.$ciRun" else "1.0-dev"
    }

    signingConfigs {
        releaseKeystore?.let { path ->
            create("release") {
                storeFile = file(path)
                storeType = "pkcs12"
                storePassword = System.getenv("PROSTO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PROSTO_KEY_ALIAS") ?: "prosto"
                keyPassword = System.getenv("PROSTO_KEY_PASSWORD") ?: System.getenv("PROSTO_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Bez klucza (lokalnie) powstaje app-release-unsigned.apk — wydania buduje tylko CI.
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Celowo bez zależności w aplikacji: tylko framework Androida i biblioteka standardowa Kotlina.
// JUnit wyłącznie do testów jednostkowych (nie trafia do APK).
dependencies {
    testImplementation("junit:junit:4.13.2")
}
