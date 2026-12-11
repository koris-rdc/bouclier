plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cuervo.bouclier"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.cuervo.bouclier"
        minSdk = 24
        targetSdk = 34
        versionCode = 14
        versionName = "4.4"
    }

    signingConfigs {
        create("release") {
            storeFile = file("bouclier.jks")
            storePassword = "bouclier2026"
            keyAlias = "bouclier"
            keyPassword = "bouclier2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
