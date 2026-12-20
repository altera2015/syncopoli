plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val abis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

android {
    namespace = "org.amoradi.syncopoli"
    compileSdk = 37
    ndkVersion = "29.0.14206865"

    defaultConfig {
        // A separate id so this fork installs next to the original Syncopoli.
        applicationId = "org.amoradi.syncopoli.fork"
        minSdk = 26
        targetSdk = 36
        versionCode = 100
        versionName = "1.0.0"
        ndk { abiFilters += abis }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing for GitHub builds: provided by CI through environment variables. Without them
    // (local builds) the release APK is left unsigned.
    val keystore = System.getenv("RELEASE_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = keystore
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // rsync and ssh are executables shipped as lib*.so. They must be extracted to the
        // native library directory, the only app location Android lets an app execute from.
        jniLibs.useLegacyPackaging = true
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add(layout.buildDirectory.dir("generated/nativeTools").get().asFile.path)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
}

// rsync and dropbear's ssh client are built with ndk-build as plain executables, then renamed
// to lib<name>.so so the APK packages them as native libraries.
val ndkBuildDir = layout.buildDirectory.dir("ndk")
val buildNativeTools by tasks.registering(Exec::class) {
    val ndkDir = androidComponents.sdkComponents.ndkDirectory
    val jniDir = file("src/main/jni")
    inputs.dir(jniDir)
    outputs.dir(ndkBuildDir)
    doFirst {
        executable = ndkDir.get().file("ndk-build").asFile.path
    }
    args(
        "-C", jniDir.path,
        "NDK_PROJECT_PATH=.",
        "APP_BUILD_SCRIPT=Android.mk",
        "NDK_APPLICATION_MK=Application.mk",
        "APP_ABI=${abis.joinToString(" ")}",
        "NDK_OUT=${ndkBuildDir.get().dir("obj").asFile.path}",
        "NDK_LIBS_OUT=${ndkBuildDir.get().dir("libs").asFile.path}",
        "-j${Runtime.getRuntime().availableProcessors()}",
    )
}

val packageNativeTools by tasks.registering(Sync::class) {
    dependsOn(buildNativeTools)
    from(ndkBuildDir.map { it.dir("libs") }) {
        include("*/rsync", "*/ssh", "*/dropbearconvert")
        rename { "lib$it.so" }
    }
    into(layout.buildDirectory.dir("generated/nativeTools"))
}

tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("JniLibFolders")) dependsOn(packageNativeTools)
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
