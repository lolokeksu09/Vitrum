plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val rustCandidate = providers.gradleProperty("vitrumRustCandidate").orNull == "true"
val optimizedRustClone = providers.gradleProperty("vitrumRustOptimizedClone").orNull == "true"
val rustReleaseQualification = providers.gradleProperty("vitrumRustReleaseQualification").orNull == "true"
val releaseBackend = providers.gradleProperty("vitrumReleaseBackend").orElse("rust").get()
require(releaseBackend in setOf("rust", "c")) { "vitrumReleaseBackend must be rust or c" }
val rustRelease = releaseBackend == "rust"
require(!rustReleaseQualification || rustRelease) { "Qualification requires Rust Release" }
require(!optimizedRustClone || rustCandidate) { "Optimized Rust Clone requires vitrumRustCandidate=true" }
require(!rustReleaseQualification || (!rustCandidate && !optimizedRustClone)) {
    "Rust release qualification must run separately from Clone qualification"
}
require(!rustReleaseQualification || System.getenv("VITRUM_KS_PASS") == null) {
    "Rust release qualification is unsigned until device acceptance"
}

android {
    namespace = "app.rayclient"
    compileSdk = 37
    compileSdkMinor = 0
    testBuildType = "clone"
    defaultConfig {
        applicationId = "app.rayclient"
        minSdk = 26
        targetSdk = 35
        versionCode = 297
        versionName = "2.1.12"
        ndk { abiFilters += listOf("arm64-v8a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "RUST_PROCESS_RUNTIME", "false")
    }
    signingConfigs {
        if (System.getenv("VITRUM_KS_PASS") != null) create("release") {
            storeFile = file("../keystore/vitrum-release.jks"); storePassword = System.getenv("VITRUM_KS_PASS")
            keyAlias = "vitrum"; keyPassword = System.getenv("VITRUM_KS_PASS")
        }
    }
    buildTypes {
        // Isolated installable test build; release/debug package IDs remain unchanged.
        create("clone") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".clone"
            versionNameSuffix = "-clone"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "RUST_PROCESS_RUNTIME", rustCandidate.toString())
            if (optimizedRustClone) {
                isDebuggable = false
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            }
        }
        release {
            buildConfigField("boolean", "RUST_PROCESS_RUNTIME", rustRelease.toString())
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    // Release uses Rust by default; C remains an explicit rollback and UI-test build.
    if (rustCandidate) {
        sourceSets.getByName("clone").jniLibs.srcDir(layout.buildDirectory.dir("rust-candidate/jniLibs").get().asFile)
        if (!optimizedRustClone) {
            sourceSets.getByName("clone").jniLibs.srcDir(layout.buildDirectory.dir("rust-device-fixture/jniLibs").get().asFile)
        }
    }
    if (rustRelease) {
        sourceSets.getByName("release").jniLibs.srcDir(layout.buildDirectory.dir("rust-candidate/jniLibs").get().asFile)
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
// Fail a direct Release build instead of silently packaging a missing backend.
if (rustRelease) {
    tasks.matching { it.name == "preReleaseBuild" }.configureEach {
        doFirst {
            val dir = layout.buildDirectory.dir("rust-candidate/jniLibs/arm64-v8a").get().asFile
            require(listOf("libvitrum_process.so", "libspawn_rust_jni.so").all {
                dir.resolve(it).isFile && dir.resolve(it).length() > 0
            }) { "Build ARM64 Rust libraries first: bash tools/build-rust-candidate.sh" }
        }
    }
}
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        if (rustRelease) variant.packaging.jniLibs.excludes.add("**/libspawn.so")
    }
    onVariants(selector().withBuildType("clone")) { variant ->
        if (rustCandidate) variant.packaging.jniLibs.excludes.add("**/libspawn.so")
    }
}
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.compose.material:material-icons-core")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
