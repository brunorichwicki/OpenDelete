import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Versão injetada pelo GitHub Actions (-PappVersionCode / -PappVersionName).
val appVersionCode: Int = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1
val appVersionName: String = (project.findProperty("appVersionName") as String?) ?: "1.0.0"

// Keystore de debug ESTÁVEL (mesma assinatura no PC e no GitHub Actions).
val debugKeystoreFile = file("opendelete-debug.keystore")
val debugKeystoreB64 = rootProject.file("keystore/opendelete-debug.keystore.b64")
if (!debugKeystoreFile.exists() && debugKeystoreB64.exists()) {
    debugKeystoreFile.writeBytes(
        Base64.getMimeDecoder().decode(debugKeystoreB64.readText())
    )
}

android {
    namespace = "com.opendelete.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.opendelete.app"
        minSdk = 33
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        create("opendeleteDebug") {
            if (debugKeystoreFile.exists()) {
                storeFile = debugKeystoreFile
                storeType = "pkcs12"
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (debugKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("opendeleteDebug")
            }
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

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Compose / AndroidX
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    // Só o conjunto básico de ícones (o "extended" inflava o APK)
    implementation("androidx.compose.material:material-icons-core")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Persistência
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Imagens (Coil 3 SEM módulo de rede: nenhum acesso à internet)
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-video:3.0.4")

    // Background
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Testes JVM
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
