plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.wangliaoqiongchen.radwk"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.wangliaoqiongchen.radwk"
        minSdk = 24
        targetSdk = 34
        versionCode = 690
        versionName = "6.9.0"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("radwk-sign.keystore")
            storePassword = "REDACTED"
            keyAlias = "radwk"
            keyPassword = "REDACTED"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    compileOnly(files("C:/Users/youyo/.gradle/caches/modules-2/files-2.1/de.robv.android.xposed/api/82/35866b507b360d4789ff389ad7386b6e8bbf6cc4/api-82.jar"))
}
