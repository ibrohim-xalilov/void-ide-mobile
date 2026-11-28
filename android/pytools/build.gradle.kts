// Python language tools for the editor: ty (completions, errors, signatures over LSP) and
// ruff (formatting), Astral's Rust binaries run as processes. They come as
// src/main/jniLibs/<abi>/lib{ty,ruff}.so from tools/fetch_tools.py (not in git).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "uz.alien.voidide.pytools"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // The device tests' APK runs the binaries too: installed as files, as in the app
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    api(project(":editor-core"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
