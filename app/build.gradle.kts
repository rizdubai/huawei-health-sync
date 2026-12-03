plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.pixelhealth.huaweisync"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pixelhealth.huaweisync"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Google Health Connect Jetpack SDK 1.1.0
    implementation("androidx.health.connect:connect-client:1.1.0")

    // WorkManager for periodic background sync
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Room database for local ECG waveform storage & sync tracking
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Password-protected Huawei Privacy Center ZIP extraction
    implementation("net.lingala.zip4j:zip4j:2.11.5")

    // Kotlinx Serialization for Huawei JSON export parsing
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Optional: Huawei HMS Health Kit (uncomment after adding agconnect-services.json)
    // implementation("com.huawei.hms:health:6.11.0.300")
    // implementation("com.huawei.hms:hwid:6.12.0.300")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
