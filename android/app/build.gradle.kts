plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "uz.alien.voidide"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "uz.alien.voidide"
        minSdk = 24
        targetSdk = 37
        versionCode = 4
        versionName = "1.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            // Only where the runner's Python exists (see runner/build.gradle.kts). Without this,
            // libraries' own 32-bit .so files would make Play offer the app to 32-bit phones,
            // where it would install but could not run any code.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        // Its own app next to the one from Play (uz.alien.voidide.debug, "Void IDE Debug"):
        // installing it never replaces, nor wipes, the store version and its projects
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
                // Keep rules: every file in src/main/keepRules (e.g. kotlin-facades.keep)
            }
        }
    }
    // Release (R8) APK to try on a phone, signed with the debug key, as uz.alien.voidide.prerelease:
    // ./gradlew assembleRelease -Pvoid.testRelease
    if (providers.gradleProperty("void.testRelease").isPresent) {
        buildTypes.getByName("release").apply {
            signingConfig = signingConfigs.getByName("debug")
            // Beside the store app on the same phone (its own data), not over it
            applicationIdSuffix = ".prerelease"
            versionNameSuffix = "-prerelease"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    // Lists the app's languages (one per values-xx folder) for the per-app language setting
    // of Android 13+; the default strings are English (src/main/res/resources.properties)
    androidResources {
        generateLocaleConfig = true
    }
    packaging {
        // ty and ruff (pytools: jniLibs/<abi>/lib{ty,ruff}.so) are programs, not libraries:
        // they must be installed as real files in nativeLibraryDir to be run
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation(project(":editor"))
    implementation(project(":pytools"))
    implementation(project(":runner"))
    implementation(project(":content"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    // Google Play's in-app updates: a new version is offered in the app (installs from Play only)
    implementation(libs.play.app.update.ktx)
    // It brings an old Fragment: activity results (its Update dialog) need 1.3 or later
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}