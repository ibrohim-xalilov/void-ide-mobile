// What the app teaches with: project templates now; samples, tutorials and error help later.
// Data, not code: assets under content/<language>/, read by ContentRepository. A language is
// a folder (content/en, later content/uz...), so translating is adding a folder.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "uz.alien.voidide.content"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
