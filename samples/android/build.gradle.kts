import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.composeCompiler)
}

// The Remaply API key: the REMAPLY_API_KEY environment variable, else REMAPLY_API_KEY in
// local.properties (git-ignored). This is all an app needs to set up; see docs/api-key.md.
fun localSetting(name: String): String = System.getenv(name)
    ?: rootProject.file("local.properties").takeIf { it.exists() }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) }.getProperty(name) }
    ?: ""

val remaplyApiKey: String = localSetting("REMAPLY_API_KEY")

// Optional, for development: another Remaply API, e.g. staging or http://10.0.2.2:8000 (a local
// API on this computer, from the emulator). Empty: the production API.
val remaplyApiBaseUrl: String = localSetting("REMAPLY_API_BASE_URL")

android {
    namespace = "com.remaply.maps.sample"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "com.remaply.maps.sample"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = project.version.toString()
        manifestPlaceholders["REMAPLY_API_KEY"] = remaplyApiKey
        buildConfigField("String", "REMAPLY_API_KEY", "\"$remaplyApiKey\"")
        buildConfigField("String", "REMAPLY_API_BASE_URL", "\"$remaplyApiBaseUrl\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
    // An app outside this repository uses the published artifact instead:
    // implementation("com.github.Remaply-Fiji.remaply-maps-sdk:remaply-maps-android:<version>")
    implementation(project(":remaply-maps-android"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
}
