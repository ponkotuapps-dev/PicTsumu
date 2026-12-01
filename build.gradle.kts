import java.nio.file.Files
import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidKotlinMultiplatform) apply false
    alias(libs.plugins.jetbrainsCompose) apply false
    alias(libs.plugins.kotlinCompose) apply false
    alias(libs.plugins.kotlinSerialization) apply false
}

val localOs = when {
    System.getProperty("os.name").startsWith("Linux", ignoreCase = true) -> "linux"
    System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> "windows"
    else -> "unsupported"
}
val localArch = when (System.getProperty("os.arch").lowercase()) {
    "amd64", "x86_64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> "unsupported"
}
val localRendererName = "pictsumu-renderer-$localOs-$localArch" + if (localOs == "windows") ".exe" else ""
val cargoRenderer = file("renderer/target/debug/pictsumu-renderer-cli" + if (localOs == "windows") ".exe" else "")
val rendererOssMetadata = providers.gradleProperty("pictsumuRendererOssMetadata").map { file(it) }
if (rendererOssMetadata.isPresent) {
    val metadata = rendererOssMetadata.get()
    val catalogues = listOf("rust-dependencies.json", "native-dependencies.json")
    subprojects {
        if (name in listOf("appJvm", "cliJvm")) {
            pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
                extensions.getByType<SourceSetContainer>().named("main") { resources.exclude(catalogues) }
                tasks.named<ProcessResources>("processResources") {
                    catalogues.forEach { name ->
                        val input = metadata.resolve(name)
                        inputs.file(input)
                        from(input)
                    }
                    val licenses = metadata.resolve("renderer-licenses")
                    inputs.dir(licenses)
                    from(licenses) { into("renderer-licenses") }
                }
            }
        }
    }
}
val buildLocalRenderer = tasks.register<Exec>("buildLocalRenderer") {
    group = "build"
    description = "Build the renderer for the current host."
    doFirst { check(localOs != "unsupported" && localArch != "unsupported") { "Unsupported host: $localOs / $localArch" } }
    workingDir("renderer")
    environment("CARGO_TARGET_DIR", file("renderer/target").absolutePath)
    commandLine("cargo", "build", "-p", "pictsumu-renderer-cli")
}
tasks.register("buildLocalArtifacts") {
    group = "build"
    description = "Build both Fat JARs and the renderer for this host."
    dependsOn(buildLocalRenderer, ":cliJvm:fatJar", ":appJvm:packageUberJarForCurrentOS")
}
tasks.register("deploy") {
    group = "distribution"
    description = "Copy host Fat JARs and renderer to the project root when contents differ."
    dependsOn("buildLocalArtifacts")
    doLast {
        val desktopJars = fileTree("appJvm/build/compose/jars").matching { include("PicTsumu-$localOs-$localArch-*.jar") }.files
        check(desktopJars.size == 1) { "Expected one Desktop uber JAR, found: $desktopJars" }
        val artifacts = listOf(
            desktopJars.single() to file("picTsumu-$localOs-$localArch.jar"),
            file("cliJvm/build/libs/picTsumuCli-fat.jar") to file("picTsumuCli-$localOs-$localArch.jar"),
            cargoRenderer to file(localRendererName),
        )
        artifacts.forEach { (source, destination) ->
            check(source.isFile) { "Missing build artifact: $source" }
            if (!destination.exists() || Files.mismatch(source.toPath(), destination.toPath()) != -1L) {
                source.copyTo(destination, overwrite = true)
                logger.lifecycle("Deployed ${destination.name}")
            } else logger.lifecycle("Unchanged ${destination.name}")
            if (source == cargoRenderer && localOs != "windows") check(destination.setExecutable(true, false))
        }
    }
}

// Parse source files with the project's Kotlin compiler so nested declarations,
// comments, and strings are checked without relying on text matching.
val kotlinStyleCompiler = configurations.create("kotlinStyleCompiler")

dependencies {
    add(kotlinStyleCompiler.name, "org.jetbrains.kotlin:kotlin-compiler-embeddable:${libs.versions.kotlin.get()}")
}

val compileKotlinStyleChecker = tasks.register<JavaExec>("compileKotlinStyleChecker") {
    val sourceFile = file("tools/kotlin-style/KotlinDeclarationOrder.kt")
    val outputDirectory = layout.buildDirectory.dir("kotlin-style/classes")
    inputs.file(sourceFile)
    inputs.files(kotlinStyleCompiler)
    outputs.dir(outputDirectory)
    classpath = kotlinStyleCompiler
    mainClass = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler"
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath",
            kotlinStyleCompiler.asPath, "-d", outputDirectory.get().asFile.absolutePath, sourceFile.absolutePath)
    })
}

val checkKotlinDeclarationOrder = tasks.register<JavaExec>("checkKotlinDeclarationOrder") {
    group = "verification"
    description = "Check Kotlin class member declaration order in all source sets."
    dependsOn(compileKotlinStyleChecker)
    classpath = files(layout.buildDirectory.dir("kotlin-style/classes")) + kotlinStyleCompiler
    mainClass = "KotlinDeclarationOrderKt"
    val kotlinSources = listOf("common", "appAndroid", "appJvm", "cliJvm", "build-logic").map { module ->
        fileTree("$module/src") { include("**/*.kt") }
    }
    inputs.files(kotlinSources)
    argumentProviders.add(CommandLineArgumentProvider {
        kotlinSources.flatMap { it.files }.sortedBy { it.path }.map { it.absolutePath }
    })
}

subprojects {
    tasks.configureEach {
        if (name == "check") dependsOn(checkKotlinDeclarationOrder)
    }
}
