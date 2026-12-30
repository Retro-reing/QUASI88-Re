plugins {
    id("com.android.application")
}

android {
    namespace = "com.quasi88re.clean"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.quasi88re.clean"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++20", "-O2", "-fexceptions", "-fno-strict-aliasing")
                cFlags += listOf("-O2", "-fno-strict-aliasing")
            }
        }
    }

    // QUASI88_RE release signing configuration (read from environment variables only)
    val quasi88ReKeystorePath = System.getenv("QUASI88_RE_KEYSTORE_PATH")
    val quasi88ReKeystorePassword = System.getenv("QUASI88_RE_KEYSTORE_PASSWORD")
    val quasi88ReKeyAlias = System.getenv("QUASI88_RE_KEY_ALIAS")
    val quasi88ReKeyPassword = System.getenv("QUASI88_RE_KEY_PASSWORD")
    val hasQuasi88ReReleaseSigning =
        !quasi88ReKeystorePath.isNullOrBlank() &&
            !quasi88ReKeystorePassword.isNullOrBlank() &&
            !quasi88ReKeyAlias.isNullOrBlank() &&
            !quasi88ReKeyPassword.isNullOrBlank()

    signingConfigs {
        create("release") {
            if (hasQuasi88ReReleaseSigning) {
                storeFile = file(quasi88ReKeystorePath!!)
                storePassword = quasi88ReKeystorePassword
                keyAlias = quasi88ReKeyAlias
                keyPassword = quasi88ReKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasQuasi88ReReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // Fallback to debug keystore for local installable test release builds
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isJniDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.documentfile:documentfile:1.0.0")
}
