plugins {
    id("com.android.library")
}

android {
    namespace = "com.nijatva.logging"
    compileSdk = 35

    defaultConfig {
        minSdk = 21            // core targets 21; every API above it is guarded
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

// Deliberately no dependencies. This module must stay framework-only, like :signature.
dependencies { }
