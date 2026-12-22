import java.util.Properties

plugins { alias(libs.plugins.android.application) }

val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.os4.alive"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.puhboo.hyperstanza"
        minSdk = 35
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0-alpha"
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (signing.getProperty("storeFile") != null) create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes { release {
        isMinifyEnabled = false
        signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
