plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.infinum.arkive.samplelib"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
    }
}
