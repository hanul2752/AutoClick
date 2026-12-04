plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hanul.autoclick"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hanul.autoclick"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "1.2.0" // 형식: 주.부.수
    }

    // 개인용 앱: 저장소에 있는 고정 키로 서명한다. 어디서 빌드해도 같은 키라 덮어 설치가 된다.
    signingConfigs {
        create("fixed") {
            storeFile = rootProject.file("signing/autoclick.jks")
            storePassword = "autoclick"
            keyAlias = "autoclick"
            keyPassword = "autoclick"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
