plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hanul.autocall"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hanul.autocall"
        minSdk = 29
        targetSdk = 35
        versionCode = 99
        versionCode = 100
        versionName = "2.35.0" // 형식: 주.부.수
    }

    // 릴리스 서명: 환경 변수로 키를 받는다 (GitHub Actions 시크릿). 키 파일은 저장소에 두지 않는다.
    val keystorePath = System.getenv("AUTOCLICK_KEYSTORE")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("AUTOCLICK_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("AUTOCLICK_KEY_ALIAS")
                keyPassword = System.getenv("AUTOCLICK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
