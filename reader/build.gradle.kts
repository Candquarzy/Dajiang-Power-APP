plugins {
    id("com.android.application") version "8.10.1"
}
android {
    namespace = "io.github.powerlite.reader"
    compileSdk = 36
    sourceSets["main"].java.srcDir("../shared/src/main/java")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    defaultConfig {
        applicationId = "io.github.powerlite.reader"
        minSdk = 28
        targetSdk = 36
    }
}
