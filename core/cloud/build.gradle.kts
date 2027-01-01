plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.claudio.cloud"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.tink.android)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    // Android has its own; on the PC the tests need one that works.
    testImplementation(libs.org.json)
}
