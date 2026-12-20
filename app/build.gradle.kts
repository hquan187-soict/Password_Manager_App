plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.password_manager_app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.password_manager_app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt")
            )
        }
    }

    buildFeatures {
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // --- Core Android ---
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)

    // --- Room Database ---
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // --- ViewModel + LiveData ---
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.process)

    // --- Coroutines ---
    implementation(libs.kotlinx.coroutines)

    // --- Networking (HIBP breach check) ---
    implementation(libs.okhttp)

    // --- Biometric ---
    implementation(libs.androidx.biometric)

    // --- Security (EncryptedSharedPreferences) ---
    implementation(libs.androidx.security.crypto)

    // --- Autofill Inline Suggestions (API 30+ / Android 11+) ---
    implementation(libs.androidx.autofill)

    // --- ViewPager2 (tabs) ---
    implementation(libs.androidx.viewpager2)

    // --- Testing ---
    testImplementation(libs.junit)
}