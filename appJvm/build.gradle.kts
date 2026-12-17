import dev.ponkotuapps.picTsumu.common.AppVersion

plugins {
    id("dev.ponkotuapps.pictsumu.shared-build-config")
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.kotlinCompose)
}

group = "dev.ponkotuapps.picTsumu.appJvm"

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":common"))
    implementation(project(":gui"))
    implementation(libs.koinCore)
    implementation(libs.kotlinxCoroutinesSwing)
    implementation(libs.kotlinxSerializationJsonJvm)
    implementation(compose.desktop.currentOs)
    testImplementation(libs.kotlinTest)
    testImplementation(libs.kotlinxCoroutinesTestJvm)
    testImplementation(libs.kotestRunnerJunit5)
    testImplementation(libs.mockk)
    testImplementation(libs.kotestAssertionsCore)
    testImplementation(libs.junitJupiterApi)
    testRuntimeOnly(libs.junitJupiterEngine)
    testRuntimeOnly(libs.junitPlatformLauncher)
}

kotlin.sourceSets.main { kotlin.srcDir("src/main/java") }
kotlin.sourceSets.test { kotlin.srcDir("src/test/java") }
tasks.processResources {
    providers.gradleProperty("pictsumuSymbols").orNull?.let { from(file(it).resolve("gui")) }
    from(rootProject.layout.projectDirectory.dir("webSite/help")) {
        into("help")
    }
}
val rendererResources = layout.buildDirectory.dir("desktopRendererResources")
val hostIsWindows = System.getProperty("os.name").startsWith("Windows")
val hostIsLinux = System.getProperty("os.name").startsWith("Linux")
val hostIsX64 = System.getProperty("os.arch") in setOf("amd64", "x86_64")
// Launch4j is a build tool. Keep its classpath separate from PicTsumu's runtime.
val launch4jTools by configurations.creating { isTransitive = false }
val launch4jNative by configurations.creating { isTransitive = false }
val launch4jHost = if (hostIsWindows) "win32" else "linux64"
dependencies {
    launch4jTools(libs.launch4j)
    launch4jTools("com.thoughtworks.xstream:xstream:1.4.21")
    launch4jTools("xpp3:xpp3_min:1.1.4c")
    launch4jNative("net.sf.launch4j:launch4j:${libs.versions.launch4j.get()}:workdir-$launch4jHost")
}
tasks.register<Sync>("prepareLaunch4j") {
    from(launch4jTools)
    from(provider { zipTree(launch4jNative.singleFile) }) {
        include("*/bin/**", "*/head/**", "*/w32api/**")
        eachFile { path = path.substringAfter('/') }
        includeEmptyDirs = false
        filePermissions { unix("755") }
    }
    into(layout.buildDirectory.dir("launch4j"))
}

val rendererName = if (hostIsWindows) "pictsumu-renderer-cli.exe" else "pictsumu-renderer-cli"
val rendererInput = providers.gradleProperty("pictsumuRenderer")
    .map { rootProject.file(it) }
    .orElse(provider { rootProject.file("renderer/target/release/$rendererName") })
// Cargo owns dependency tracking, including native libraries and build scripts.
// Run it on every relevant Gradle invocation and let Cargo decide what to rebuild.
val buildDesktopRenderer = tasks.register<Exec>("buildDesktopRenderer") {
    onlyIf { !providers.gradleProperty("pictsumuRenderer").isPresent }
    doFirst {
        check(
            (hostIsWindows || hostIsLinux) && hostIsX64
        ) { "Desktop renderer packaging supports Windows/Linux x64 only" }
    }
    workingDir(rootProject.file("renderer"))
    environment("CARGO_TARGET_DIR", rootProject.file("renderer/target").absolutePath)
    commandLine("cargo", "build", "--release", "-p", "pictsumu-renderer-cli")
}
val buildDevelopmentRenderer = tasks.register<Exec>("buildDevelopmentRenderer") {
    onlyIf { System.getenv("PICTSUMU_ENGINE_CLI").isNullOrBlank() }
    workingDir(rootProject.file("renderer"))
    environment("CARGO_TARGET_DIR", rootProject.file("renderer/target").absolutePath)
    commandLine("cargo", "build", "-p", "pictsumu-renderer-cli")
}
val verifyDesktopRenderer = tasks.register("verifyDesktopRenderer") {
    dependsOn(buildDesktopRenderer)
    doLast {
        check(
            (hostIsWindows || hostIsLinux) && hostIsX64
        ) { "Desktop renderer packaging supports Windows/Linux x64 only" }
        check(rendererInput.get().isFile) {
            "Desktop renderer not found: ${rendererInput.get()}. Build it first; see README.md or set " +
                "-PpictsumuRenderer."
        }
    }
}
val generateOssInfo = tasks.register<GenerateOssInfo>("generateOssInfo") {
    runtime(configurations.runtimeClasspath.get())
    resources.set(layout.buildDirectory.dir("generated/oss/main"))
    if (hostIsWindows) {
        rendererTarget.set("windows")
    } else {
        rendererTarget.set("linux")
        inputs.file("/var/lib/dpkg/status")
        dependsOn(verifyDesktopRenderer)
        linuxRenderer.set(layout.file(rendererInput))
    }
}
sourceSets.main { resources.srcDir(generateOssInfo) }

val prepareDesktopRenderer = tasks.register<Sync>("prepareDesktopRenderer") {
    dependsOn(verifyDesktopRenderer)
    from(rendererInput) {
        into("common")
        rename { rendererName }
    }
    into(rendererResources)
}
compose.desktop {
    application {
        mainClass = "dev.ponkotuapps.picTsumu.appJvm.MainKt"
        if (providers.gradleProperty("pictsumuSystemJava").orNull != "true") {
            val runtimeJdk = file(javaHome)
            generateOssInfo.configure { desktopJdk.set(runtimeJdk) }
            prepareDesktopRenderer.configure {
                from(runtimeJdk) {
                    include("readme.txt", "DISCLAIMER", "release")
                    into("common/java-runtime")
                }
            }
        }
        buildTypes.release.proguard {
            obfuscate.set(true)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }
        nativeDistributions {
            packageName = "PicTsumu"
            packageVersion = providers.gradleProperty("pictsumuPackageVersion").orNull ?: run {
                val code = AppVersion.versionCode
                if (hostIsWindows) {
                    "${code ushr 24}.${(code ushr 16) and 0xff}.${code and 0xffff}"
                } else {
                    code.toString()
                }
            }
            appResourcesRootDir.set(rendererResources)
        }
    }
}
tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(prepareDesktopRenderer)
    inputs.dir(rendererResources)
}
tasks.matching { it.name == "run" }.configureEach {
    dependsOn(buildDevelopmentRenderer)
    if (this is JavaExec) systemProperty("pictsumu.debug", "true")
}
tasks.matching { it.name == "createReleaseDistributable" }.configureEach {
    dependsOn(tasks.matching { it.name == "prepareAppResources" })
}
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }.configureEach {
    inputs.dir(rendererResources)
    doLast {
        if (hostIsLinux) {
            val packaged = outputs.files.asFileTree.matching { include("**/resources/$rendererName") }.files
            check(packaged.size == 1) { "Cannot locate renderer in Desktop distribution: $packaged" }
            val executable = packaged.single()
            check(executable.setExecutable(true, false) && executable.canExecute()) {
                "Cannot make packaged renderer executable: $executable"
            }
        }
    }
}
tasks.test {
    dependsOn(buildDevelopmentRenderer)
    useJUnitPlatform()
    systemProperty("pictsumu.test.root", rootProject.projectDir.absolutePath)
    doFirst { systemProperty("pictsumu.test.classpath", classpath.asPath) }
    val defaultTestRenderer = if (hostIsWindows) {
        "renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe"
    } else {
        "renderer/target/debug/pictsumu-renderer-cli"
    }
    val testRenderer = System.getenv("PICTSUMU_ENGINE_CLI")?.let { file(it) } ?: rootProject.file(defaultTestRenderer)
    systemProperty("pictsumu.test.renderer", testRenderer.absolutePath)
    inputs.file(testRenderer).optional()
    inputs.file(rootProject.file("tests/fixtures/rgb8-adam7.png"))
}
