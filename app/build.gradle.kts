plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.pla.voice"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pla.voice"
        minSdk = 24
        targetSdk = 34
        // RONDE 24: nomor versi naik OTOMATIS tiap build CI (nomor
        // run GitHub Actions), supaya PLA Store selalu bisa melihat
        // ada pembaruan — versi statis 1/1.0 membuat toko mengira
        // yang terpasang sudah paling baru. Build lokal tanpa CI
        // tetap 1/1.0.
        val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        versionCode = ciRun ?: 1
        versionName = if (ciRun != null) "1.0.$ciRun" else "1.0"
    }

    signingConfigs {
        // RONDE 20b (perintah Lutfi: kunci yang sama seperti PLA
        // Game, supaya update bisa langsung ditimpa tanpa lepas
        // pasang). Kunci dibaca dari environment PLA_* yang diisi
        // workflow dari GitHub Secrets repo ini (keystore yang sama
        // persis dengan PLA Game). Cara lama — debug.keystore yang
        // dibuat BARU oleh CI di setiap build — membuat sidik
        // sertifikat APK berubah di SETIAP ronde, itulah sebabnya
        // update selama ini tidak bisa langsung ditimpa.
        create("release") {
            val keystorePath = System.getenv("PLA_KEYSTORE_FILE")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("PLA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PLA_KEY_ALIAS")
                keyPassword = System.getenv("PLA_KEY_PASSWORD") ?: System.getenv("PLA_KEYSTORE_PASSWORD")
            }
        }
    }

    // RONDE 13: APK dipisah per arsitektur CPU. Library native ML Kit untuk
    // arsitektur lain tidak lagi ikut di APK yang dipasang pengguna; fungsi
    // identik, murni pengemasan. Artifact CI berisi APK arm64-v8a.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            // RONDE 13: penyusutan release (R8 + shrink resources) dengan
            // aturan keep di proguard-rules.pro (Room, ML Kit).
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures { viewBinding = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Google Tasks dihapus
    // RONDE 5: terjemahan LOKAL di perangkat dengan ML Kit Translate.
    // Model bahasa TIDAK dibundel; pengguna mengunduhnya sendiri dari
    // pengaturan (lihat TranslationManager).
    implementation("com.google.mlkit:translate:17.0.3")

    // RONDE 21: unit test JVM untuk logika murni (HoverTyping) —
    // bukti komputer sebelum uji HP, sesuai aturan Lutfi.
    testImplementation("junit:junit:4.13.2")
}