import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// ABIs produced by the CI native build. Override with -PtargetAbis=arm64-v8a
val targetAbis: List<String> = (project.findProperty("targetAbis") as String?)
    ?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
    ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")

// NDK used for the JNI layer. Kept in gradle.properties so it stays in sync
// with mpv-android/buildscripts (single libc++ runtime, see docs/NATIVE.md).
val mpvNdkVersion = (project.findProperty("mpvNdkVersion") as String?) ?: "30.0.16248370"

// Escape hatch for UI-only work on a machine without the NDK.
val disableNative = (project.findProperty("disableNative") as String?)?.toBoolean() ?: false

// Release signing is only configured when keystore.properties exists
// (CI writes it from repository secrets; it is git-ignored).
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.fabiangs.mpvworkstation"
    compileSdk = 35
    ndkVersion = mpvNdkVersion

    defaultConfig {
        applicationId = "com.fabiangs.mpvworkstation"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        resourceConfigurations += listOf("en", "es")
        ndk {
            abiFilters += targetAbis
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DCMAKE_BUILD_TYPE=RelWithDebInfo"
                )
                cppFlags += listOf("-std=c++17", "-fno-exceptions", "-fno-rtti")
            }
        }
    }

    signingConfigs {
        if (keystoreProperties.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isJniDebuggable = false
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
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

    if (!disableNative) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    packaging {
        jniLibs {
            // libmpv is mmapped directly from the APK: keep it uncompressed.
            useLegacyPackaging = false
            // Both NDK-matched jniLibs and CMake c++_shared ship libc++_shared.so.
            pickFirsts += setOf("**/libc++_shared.so")
            // Never bundle NDK system stub libraries inside the APK.
            excludes += setOf(
                "**/libc.so",
                "**/libdl.so",
                "**/libm.so",
                "**/libz.so",
                "**/libandroid.so",
                "**/libEGL.so",
                "**/libOpenSLES.so",
                "**/libmediandk.so"
            )
        }
        resources {
            excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES")
        }
    }

    lint {
        // Native integration cannot be validated by lint; fail CI on errors only.
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.media)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
