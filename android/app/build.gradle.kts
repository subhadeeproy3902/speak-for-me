import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
// Where the app's own signing key is: a line "signing=/path/to/key.properties" in local.properties, which never goes online.
// Without it the app is signed with this computer's test key. That is fine for trying things out, but it cannot update a released app.
val signing = rootProject.file("local.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } }.getProperty("signing") }?.let { rootProject.file(it) }?.takeIf { it.exists() }

android {
    namespace = "io.github.subhadeeproy3902.speakforme"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    ndkVersion = "30.0.16248370"
    defaultConfig {
        applicationId = "io.github.subhadeeproy3902.speakforme"   // never change it: Android would take it for another app
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += "arm64-v8a" }   // every phone since about 2017
    }
    sourceSets["main"].kotlin.directories += "../ui/src/kotlin"   // the screens, shared with the picture tool
    if (signing != null) signingConfigs.create("own") {
        val p = Properties().apply { signing.inputStream().use { load(it) } }
        storeFile = signing.resolveSibling(p.getProperty("storeFile")); storePassword = p.getProperty("storePassword"); keyAlias = p.getProperty("keyAlias"); keyPassword = p.getProperty("storePassword")
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (signing != null) "own" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // The same optimized app with a door for checks over the cable (src/probe). Only adb can use it. Never give this one to anybody.
        create("probe") { initWith(getByName("release")); matchingFallbacks += "release" }
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += listOf("bin", "spm", "onnx", "raw") }   // read straight from the app file, without a copy
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    packaging { resources.excludes += listOf("META-INF/**/*.kotlin_module", "META-INF/*.version", "DebugProbesKt.bin", "kotlin/**") }
    lint { abortOnError = true; checkReleaseBuilds = false; disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi",
        "ModifierParameter", "ChromeOsAbiSupport", "UsableSpace", "InlinedApi") }
}
dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
}
