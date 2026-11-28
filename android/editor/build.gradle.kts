// The code editor view: drawing, touch, keyboard, selection, popups. Language help is not
// here: the app listens to the view and edits back (see CodeView).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "uz.alien.voidide.editor"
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
}

dependencies {
    api(project(":editor-core"))
    implementation(libs.androidx.core.ktx)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
