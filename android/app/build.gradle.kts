plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}
android {
    namespace = "io.aznorix.connect"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.aznorix.connect"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.2-dev"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.squareup.okhttp3:okhttp:4.12.0") }
