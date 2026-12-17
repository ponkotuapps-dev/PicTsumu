import com.android.apksig.ApkVerifier
import dev.ponkotuapps.picTsumu.common.AppVersion
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("dev.ponkotuapps.pictsumu.shared-build-config")
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinCompose)
}

val signingDirectory = layout.projectDirectory.dir("signing").asFile
fun signingProperties(name: String): Properties? {
    val config = signingDirectory.resolve("$name.properties")
    if (!config.isFile) return null
    return Properties().apply { config.reader(Charsets.UTF_8).use(::load) }.also { properties ->
        listOf("storeFile", "storePassword", "keyAlias", "keyPassword").forEach { key ->
            require(!properties.getProperty(key).isNullOrBlank()) { "Missing $key in $config" }
        }
    }
}
val debugSigning = signingProperties("debug")
val releaseSigning = signingProperties("release")
val optimizedDebugRenderer = providers.gradleProperty(
    "pictsumuOptimizedDebugRenderer"
).map(String::toBoolean).orElse(false)

val packageArm64Only = providers.gradleProperty("pictsumuArm64Only").orNull.toBoolean()

android {
    namespace = "dev.ponkotuapps.picTsumu.appAndroid"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.ponkotuapps.picTsumu.appAndroid"
        versionCode = AppVersion.versionCode
        versionName = AppVersion.versionCode.toString()
        minSdk = 29
        //noinspection EditedTargetSdkVersion
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += "arm64-v8a"
            if (!packageArm64Only) abiFilters += "x86_64"
        }
    }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt") }
    }
    packaging.resources.pickFirsts += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    sourceSets.getByName("androidTest").assets.directories.add(rootProject.file("tests/fixtures").absolutePath)
    buildFeatures { compose = true }
    testOptions.unitTests.all { it.useJUnit() }
    signingConfigs {
        if (debugSigning != null) {
            getByName("debug") {
                storeFile = signingDirectory.resolve(debugSigning.getProperty("storeFile"))
                storePassword = debugSigning.getProperty("storePassword")
                keyAlias = debugSigning.getProperty("keyAlias")
                keyPassword = debugSigning.getProperty("keyPassword")
            }
        }
        create("configuredRelease") {
            if (releaseSigning != null) {
                storeFile = signingDirectory.resolve(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            externalNativeBuild.cmake.arguments +=
                "-DPICTSUMU_OPTIMIZED_DEBUG_RENDERER=${if (optimizedDebugRenderer.get()) "ON" else "OFF"}"
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("configuredRelease")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    providers.gradleProperty("pictsumuSymbols").orNull?.let {
        sourceSets.getByName("release").resources.directories.add(file(it).resolve("android").absolutePath)
    }
}

tasks.register("verifyReleaseApkSignature") {
    group = "verification"
    description = "Verify the release APK signature against the configured release certificate."
    dependsOn("assembleRelease")
    val apk = layout.buildDirectory.file("outputs/apk/release/appAndroid-release.apk")
    val config = releaseSigning
    val directory = signingDirectory
    doLast {
        val signing = checkNotNull(config) { "Missing appAndroid/signing/release.properties" }
        val alias = signing.getProperty("keyAlias")
        val store = KeyStore.getInstance(
            directory.resolve(signing.getProperty("storeFile")),
            signing.getProperty("storePassword").toCharArray()
        )
        check(store.isKeyEntry(alias)) { "Missing release signing key in the configured keystore" }
        val expected = checkNotNull(store.getCertificate(alias)) { "Missing release signing certificate" }
        val result = ApkVerifier.Builder(apk.get().asFile).build().verify()
        check(result.isVerified) { "Invalid APK signature: ${result.allErrors}" }
        val signer = checkNotNull(result.signerCertificates.singleOrNull()) {
            "Expected exactly one APK signer, got ${result.signerCertificates.size}"
        }
        val sha256 = MessageDigest.getInstance("SHA-256")
        val fingerprint = sha256.digest(signer.encoded).toHexString()
        val expectedFingerprint = sha256.digest(expected.encoded).toHexString()
        check(fingerprint == expectedFingerprint) {
            "APK signing certificate SHA-256 mismatch: expected $expectedFingerprint, got $fingerprint"
        }
        logger.lifecycle("Verified APK signing certificate SHA-256: $fingerprint")
    }
}

val ndkDirectory = providers.environmentVariable("ANDROID_NDK_HOME")
    .orElse(androidComponents.sdkComponents.ndkDirectory.map { it.asFile.absolutePath })

// Package the website help without tracking a second copy of its files.
androidComponents.onVariants { variant ->
    val variantName = variant.name
    val oss = tasks.register<GenerateOssInfo>("generate${variantName.replaceFirstChar(Char::uppercase)}OssInfo") {
        runtime(variant.runtimeConfiguration)
        rendererTarget.set(if (packageArm64Only) "android-arm64" else "android")
        resources.set(layout.buildDirectory.dir("generated/oss/$variantName"))
        androidAssets.set(layout.buildDirectory.dir("generated/ossAssets/$variantName"))
        ndkHome.set(layout.dir(ndkDirectory.map { file(it) }))
    }
    variant.sources.res?.addGeneratedSourceDirectory(oss, GenerateOssInfo::resources)
    variant.sources.assets?.addGeneratedSourceDirectory(oss, GenerateOssInfo::androidAssets)
    val prepareHelpAssets = tasks.register<PrepareHelpAssets>(
        "prepare${variantName.replaceFirstChar(Char::uppercase)}HelpAssets"
    ) {
        helpDirectory.set(rootProject.layout.projectDirectory.dir("webSite/help"))
        assetsDirectory.set(layout.buildDirectory.dir("generated/helpAssets/$variantName"))
    }
    variant.sources.assets?.addGeneratedSourceDirectory(prepareHelpAssets, PrepareHelpAssets::assetsDirectory)
}

tasks.matching { it.name == "validateSigningRelease" }.configureEach {
    doFirst {
        check(releaseSigning != null) {
            "Release signing requires appAndroid/signing/release.properties; see docs/AndroidSigning.md"
        }
    }
}

dependencies {
    implementation(project(":common"))
    implementation(project(":gui"))
    implementation(libs.composeFoundation)
    implementation(libs.composeMaterial3)
    implementation(libs.koinAndroid)
    implementation(libs.kotlinxCoroutinesAndroid)
    implementation(libs.kotlinxSerializationJson)
    implementation(libs.androidxActivityCompose)
    testImplementation(libs.kotestRunnerJunit4)
    testImplementation(libs.kotlinxCoroutinesTestJvm)
    testImplementation(libs.mockk)
    testImplementation(libs.kotestAssertionsCore)
    androidTestImplementation(libs.androidxTestRunner)
    // Espresso 3.5 uses a hidden InputManager method removed on Android 17.
    androidTestImplementation(libs.androidxEspressoCore)
    androidTestImplementation(libs.androidxTestJunit)
    androidTestImplementation(libs.androidxComposeUiTestJunit4)
    debugImplementation(libs.androidxComposeUiTestManifest)
    androidTestImplementation(libs.kotestRunnerJunit4)
    androidTestImplementation(libs.kotestAssertionsCore)
}

val rustTargets = mapOf("arm64-v8a" to "aarch64-linux-android", "x86_64" to "x86_64-linux-android")
val rustBuilds = listOf("debug", "release").associateWith { profile ->
    rustTargets.filterKeys { !packageArm64Only || it == "arm64-v8a" }.map { (abi, target) ->
        tasks.register<Exec>(
            "buildRust${profile.replaceFirstChar(Char::uppercase)}${if (abi == "arm64-v8a") "Arm64" else "X86_64"}"
        ) {
            description = "Build the $profile Rust renderer for $abi"
            workingDir(rootProject.projectDir)
            val args =
                mutableListOf(
                    "cargo", "run", "--manifest-path", "renderer/Cargo.toml", "-p", "xtask", "--", "build",
                    "android", abi
                )
            if (profile == "release") args.add("--release")
            commandLine(args)
            doFirst { environment("ANDROID_NDK_HOME", ndkDirectory.get()) }
            val prefixVariable = if (abi ==
                "arm64-v8a"
            ) {
                "PICTSUMU_ANDROID_ARM64_PREFIX"
            } else {
                "PICTSUMU_ANDROID_X86_64_PREFIX"
            }
            val triplet = if (abi == "arm64-v8a") "arm64-android" else "x64-android"
            val defaultVcpkgRoot = rootProject.layout.projectDirectory.dir("vcpkg").asFile.absolutePath
            val defaultPrefix = providers.environmentVariable("VCPKG_ROOT").orElse(defaultVcpkgRoot)
                .map { root -> file("$root/installed/$triplet").absolutePath }
            val nativePrefix = providers.environmentVariable(prefixVariable).orElse(defaultPrefix)
            inputs.property("nativePrefix", nativePrefix)
            inputs.property("encodedRustFlags", providers.environmentVariable("CARGO_ENCODED_RUSTFLAGS").orElse(""))
            inputs.files(
                nativePrefix.map { prefix ->
                    listOf(
                        file(
                            "$prefix/include/ft2build.h"
                        ),
                        file("$prefix/include/freetype/freetype.h"), file("$prefix/lib/libfreetype.a"),
                        file("$prefix/include/png.h"), file("$prefix/include/jpeglib.h"),
                        file("$prefix/include/webp/decode.h"), file("$prefix/include/webp/encode.h"),
                        file("$prefix/lib/libpng16.a"), file("$prefix/lib/libjpeg.a"), file("$prefix/lib/libwebp.a"),
                        file("$prefix/lib/libsharpyuv.a"),
                    )
                }
            )
            inputs.property("ndkDirectory", ndkDirectory)
            inputs.files(fileTree(rootProject.file("renderer")) { exclude("target/**") })
            outputs.file(rootProject.file("renderer/target/$target/$profile/libpictsumu_renderer_android.a"))
        }
    }
}
tasks.configureEach {
    if (name.startsWith("configureCMake") || name.startsWith("buildCMake")) {
        dependsOn(
            rustBuilds.getValue(if (name.contains("Debug") && !optimizedDebugRenderer.get()) "debug" else "release")
        )
    }
}
