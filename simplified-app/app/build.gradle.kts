plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Builds are signed with the key in ../signing so every new APK installs over the last one and keeps
// your data. If SIMPLIFIED_KEYSTORE_FILE and SIMPLIFIED_KEYSTORE_PASSWORD are set (GitHub secrets),
// that private key is used instead.
val privateKeyFile: File? = System.getenv("SIMPLIFIED_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
val usePrivateKey = privateKeyFile != null && !System.getenv("SIMPLIFIED_KEYSTORE_PASSWORD").isNullOrEmpty()

android {
    namespace = "com.simplified.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.shreyas.simplified"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (usePrivateKey) {
                storeFile = privateKeyFile
                storePassword = System.getenv("SIMPLIFIED_KEYSTORE_PASSWORD")
                keyAlias = "simplified"
                keyPassword = System.getenv("SIMPLIFIED_KEYSTORE_PASSWORD")
            } else {
                storeFile = file("../signing/simplified-release.jks")
                storePassword = "simplified-app"
                keyAlias = "simplified"
                keyPassword = "simplified-app"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // Same id and key as release, so a test build exercises the real app.
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/*.kotlin_module")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.fragment:fragment-ktx:1.8.8")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-process:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
