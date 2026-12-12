plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.gianlucagiorgi.wilco"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gianlucagiorgi.wilco"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        buildConfigField("String", "SERVER_URL", "\"https://wilco-ai.giorgi-gian.workers.dev\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Chiave SOLO per i test: e' sempre la stessa, cosi' ogni nuova build si installa
    // sopra la precedente senza disinstallare e senza perdere i dati.
    // La chiave di pubblicazione su Play sara' un'altra e non stara' mai nel repo.
    signingConfigs {
        create("test") {
            storeFile = rootProject.file("test-signing/wilco-test.jks")
            storePassword = "wilcotest"
            keyAlias = "wilcotest"
            keyPassword = "wilcotest"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("test") }
        release { isMinifyEnabled = false }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // X25519 identico a CryptoKit (Curve25519) per i collegamenti diretti con iPhone
    implementation("org.bouncycastle:bcprov-jdk18on:1.79")
}
