// Runs the learner's Python: Chaquopy's interpreter in its own process (:runner), the console,
// input(), the canvas module and the libraries learners use (bots, web backends).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.chaquopy)
}

android {
    namespace = "uz.alien.voidide.runner"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            // The interpreter is native: arm64 for phones, x86_64 for emulators
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

chaquopy {
    defaultConfig {
        // 3.13+: the best fit for 16 KB page devices
        version = "3.13"
        pip {
            // pydantic-core has no Android wheels on PyPI: tools/build_pydantic_core.py makes them
            options("--find-links", file("wheels").path)
            install("aiogram==3.34.0")
            // Web backends: FastAPI on uvicorn, SQLite through SQLAlchemy, .env files.
            // All pure Python; pydantic stays the one aiogram pins (< 2.15).
            install("fastapi==0.165.0")
            install("uvicorn==0.54.0")
            install("sqlalchemy==2.1.9")
            install("python-dotenv==1.2.4")
            install("pydantic-settings==2.16.3")
        }
        // Real .py files on disk (not .pyc in Chaquopy's asset archive) for the editor's ty
        // completions: our own modules and the libraries learners use. Our modules must be
        // packages (canvas/__init__.py): extractPackages ignores single-file modules
        // (typing_extensions comes with ty's typeshed). Keep in step with RunnerService.EDITOR_SOURCES.
        extractPackages(
            "canvas", "nanogame", "aiogram",
            "fastapi", "starlette", "pydantic", "pydantic_core", "pydantic_settings",
            "annotated_doc", "annotated_types", "typing_inspection",
            "sqlalchemy", "uvicorn", "dotenv",
        )
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
