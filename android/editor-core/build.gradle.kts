// The editor's logic in plain Kotlin: lexer, layout, undo, brackets, completion ranking,
// smart editing, snippets, theme data. No Android here, so its tests run on the JVM.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_11 }
}

dependencies {
    testImplementation(libs.junit)
}
