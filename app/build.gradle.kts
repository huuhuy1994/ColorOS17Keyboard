plugins {
    id("com.android.application")
}

val ciBuildNumber = (project.findProperty("ciBuildNumber") as? String)?.toIntOrNull() ?: 0
val permanentKeystoreFile = file("coloros17-signing.jks")

android {
    namespace = "com.example.coloros17ime"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.coloros17ime"
        minSdk = 26
        targetSdk = 37
        // Monotonic versionCode: strictly increases on every CI build for seamless in-place updates
        versionCode = 14000 + ciBuildNumber
        versionName = if (ciBuildNumber > 0) "14.0.$ciBuildNumber" else "14.0.0"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        // Fixed permanent keystore so every Debug & default Release build shares the exact same signature.
        // Android will upgrade in-place WITHOUT uninstalling or losing user settings/data!
        create("permanent") {
            storeFile = permanentKeystoreFile
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "coloros17update"
            keyAlias = System.getenv("KEY_ALIAS") ?: "coloros17key"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "coloros17update"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            if (permanentKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("permanent")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Use injected secret keystore if provided via CI properties, otherwise use permanent keystore
            if (!project.hasProperty("android.injected.signing.store.file") && permanentKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("permanent")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
