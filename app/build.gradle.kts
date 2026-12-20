plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val abis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
val minSdkVersion = 26
val nativeToolsDir = layout.buildDirectory.dir("generated/nativeTools")

android {
    androidResources {
        // Lets people pick the app's language in Android's settings (Android 13+).
        generateLocaleConfig = true
        // Only languages the app itself is translated to, so library screens don't switch alone.
        localeFilters += listOf("en", "cs", "de", "es", "fr", "it", "ja", "nl", "pt", "ru", "uk")
    }
    namespace = "org.amoradi.syncopoli"
    compileSdk = 37
    ndkVersion = "29.0.14206865"

    defaultConfig {
        // A separate id so this fork installs next to the original Syncopoli.
        applicationId = "org.amoradi.syncopoli.fork"
        minSdk = minSdkVersion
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
            jniLibs.directories.add(nativeToolsDir.get().asFile.path)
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

// rsync, Dropbear's ssh client and dropbearconvert are cross-compiled from pinned upstream
// releases by native/build.sh, as plain executables named lib<name>.so so the APK installs them
// where the app may run them.
val packageNativeTools by tasks.registering(Exec::class) {
    val ndkDir = androidComponents.sdkComponents.ndkDirectory
    val nativeDir = rootProject.file("native")
    val workDir = layout.buildDirectory.dir("native")
    inputs.dir(nativeDir)
    inputs.property("abis", abis)
    outputs.dir(nativeToolsDir)
    executable = "bash"
    doFirst {
        nativeToolsDir.get().asFile.deleteRecursively()
        args(
            nativeDir.resolve("build.sh").path,
            ndkDir.get().asFile.path,
            workDir.get().asFile.path,
            nativeToolsDir.get().asFile.path,
            minSdkVersion.toString(),
            *abis.toTypedArray(),
        )
    }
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
