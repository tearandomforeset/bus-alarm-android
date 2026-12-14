plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "kr.busalarm"
    compileSdk = 35

    defaultConfig {
        applicationId = "kr.busalarm"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // 개인 설치용 고정 서명키: 빌드마다 같은 키라서 새 버전을 덮어 설치할 수 있다.
    signingConfigs {
        create("fixed") {
            storeFile = file("busalarm.keystore")
            storePassword = "busalarm"
            keyAlias = "busalarm"
            keyPassword = "busalarm"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
