import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.report.SarifReportMerger
import io.gitlab.arturbosch.detekt.report.XmlReportMerger
import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.w3c.dom.Element
import java.nio.file.Files

plugins {
    alias(libs.plugins.detekt)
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
    doFirst {
        check(
            localOs != "unsupported" && localArch != "unsupported"
        ) { "Unsupported host: $localOs / $localArch" }
    }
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
        val desktopJars = fileTree(
            "appJvm/build/compose/jars"
        ).matching { include("PicTsumu-$localOs-$localArch-*.jar") }.files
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
            } else {
                logger.lifecycle("Unchanged ${destination.name}")
            }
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
    argumentProviders.add(
        CommandLineArgumentProvider {
            listOf(
                "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath",
                kotlinStyleCompiler.asPath, "-d", outputDirectory.get().asFile.absolutePath, sourceFile.absolutePath
            )
        }
    )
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
    argumentProviders.add(
        CommandLineArgumentProvider {
            kotlinSources.flatMap { it.files }.sortedBy { it.path }.map { it.absolutePath }
        }
    )
}

subprojects {
    tasks.configureEach {
        if (name == "check") dependsOn(checkKotlinDeclarationOrder)
    }
}

// Analyze each JVM compilation with its actual dependencies, rather than mixing Android and Desktop types.
val detektConfig = rootProject.file(".config/detekt.yaml")
detekt {
    config.setFrom(detektConfig)
    toolVersion = libs.versions.detekt.get()
    allRules = true
    buildUponDefaultConfig = true
    autoCorrect = false
    basePath = rootDir.absolutePath
    // Build scripts are not ordinary KotlinCompile inputs.
    source.setFrom(
        files("build.gradle.kts", "settings.gradle.kts"),
        listOf("common", "appAndroid", "appJvm", "cliJvm", "build-logic").map { module ->
            fileTree(module) { include("build.gradle.kts", "settings.gradle.kts") }
        },
    )
}

dependencies {
    detektPlugins(libs.detektFormatting)
    detektPlugins(libs.detektRulesLibraries)
    detektPlugins(libs.detektRulesRuleauthors)
}

val detektEngine = configurations.getByName("detekt")
val detektRulePlugins = configurations.getByName("detektPlugins")
val detektGradleClasspath = configurations.detachedConfiguration(dependencies.gradleApi())
val detektAll = tasks.named<Detekt>("detekt")

fun Detekt.configureAnalysis(typeResolution: Boolean = true) {
    detektClasspath.setFrom(detektEngine)
    pluginClasspath.setFrom(detektRulePlugins)
    config.setFrom(detektConfig)
    allRules = true
    buildUponDefaultConfig = true
    autoCorrect = false
    basePath = rootDir.absolutePath
    jdkHome.set(file(System.getProperty("java.home")))
    val reportDir = project.layout.buildDirectory.dir("reports/detekt")
    val taskName = name
    reports {
        val formats = listOf(xml to "xml", html to "html", md to "md", sarif to "sarif", txt to "txt")
        formats.forEach { (report, extension) ->
            report.required.set(true)
            report.outputLocation.set(reportDir.map { it.file("$taskName.$extension") })
        }
    }
    doFirst {
        if (typeResolution) check(!classpath.isEmpty) { "Missing type-resolution classpath for $path" }
        logger.lifecycle("$path: ${source.files.size} source files, ${classpath.files.size} classpath entries")
    }
}

// Let the aggregate run all compilations before failing on their findings.
val typedDetektTasks = mutableListOf<TaskProvider<Detekt>>()
val detektTools = tasks.register<Detekt>("detektTools") {
    configureAnalysis()
    source(fileTree("tools") { include("**/*.kt", "**/*.kts") })
    classpath.from(kotlinStyleCompiler)
    jvmTarget = "17"
    ignoreFailures = true
}
typedDetektTasks += detektTools
val detektBuildLogic = tasks.register<Detekt>("detektBuildLogic") {
    configureAnalysis()
    source(fileTree("build-logic/src") { include("**/*.kt") })
    classpath.from(detektGradleClasspath, buildscript.configurations.getByName("classpath"))
    jvmTarget = "17"
    ignoreFailures = true
}
typedDetektTasks += detektBuildLogic
val compilationTasks = mapOf(
    "common" to listOf(
        "compileKotlinDesktop",
        "compileTestKotlinDesktop",
        "compileAndroidMain",
        "compileAndroidHostTest",
    ),
    "appAndroid" to listOf(
        "compileDebugKotlin",
        "compileReleaseKotlin",
        "compileDebugAndroidTestKotlin",
        "compileDebugUnitTestKotlin",
    ),
    "appJvm" to listOf("compileKotlin", "compileTestKotlin"),
    "cliJvm" to listOf("compileKotlin", "compileTestKotlin"),
)

gradle.projectsEvaluated {
    subprojects {
        compilationTasks.getValue(name).forEach { compilationName ->
            val compilation = tasks.named<KotlinCompile>(compilationName)
            val analysisName = "detekt" + compilationName.replaceFirstChar { it.uppercaseChar() }
            val analysis = tasks.register<Detekt>(analysisName) {
                configureAnalysis()
                // The compiled output supplies generated declarations without reporting on generated source.
                val sourceRoot = projectDir.resolve("src").toPath()
                setSource(compilation.map { it.sources })
                exclude { !it.file.toPath().startsWith(sourceRoot) }
                classpath.from(
                    compilation.map { it.libraries },
                    compilation.map { it.friendPaths },
                    compilation.flatMap { it.destinationDirectory },
                )
                jvmTarget = compilation.get().compilerOptions.jvmTarget.orNull?.target ?: "17"
                dependsOn(compilation)
                ignoreFailures = true
            }
            typedDetektTasks += analysis
        }
    }
}

gradle.projectsEvaluated {
    detektAll.configure {
        // Detekt 1.x crashes on Gradle Kotlin DSL scripts with type resolution enabled.
        configureAnalysis(typeResolution = false)
        dependsOn(typedDetektTasks)
        ignoreFailures = true
        // Each report is independent, since shared code can resolve differently on different targets.
        // A failed analysis still fails its Gradle task; findings alone are aggregated here.
        val typedXmlReports = typedDetektTasks.map { it.flatMap { task -> task.xmlReportFile } }
        val typedSarifReports = typedDetektTasks.map { it.flatMap { task -> task.sarifReportFile } }
        inputs.files(typedXmlReports, typedSarifReports)
        val xmlReports = typedXmlReports + xmlReportFile
        val sarifReports = typedSarifReports + sarifReportFile
        val mergedXml = layout.buildDirectory.file("reports/detekt/detekt-all.xml")
        val mergedSarif = layout.buildDirectory.file("reports/detekt/detekt-all.sarif")
        outputs.files(mergedXml, mergedSarif)
        doLast {
            val xmlFiles = xmlReports.map { it.get().asFile }
            val sarifFiles = sarifReports.map { it.get().asFile }
            check(xmlFiles.all { it.isFile } && sarifFiles.all { it.isFile }) { "Missing Detekt report" }
            XmlReportMerger.merge(xmlFiles, mergedXml.get().asFile)
            SarifReportMerger.merge(sarifFiles, mergedSarif.get().asFile)
            val findings = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(mergedXml.get().asFile).getElementsByTagName("error")
            for (index in 0 until findings.length) {
                val finding = findings.item(index) as Element
                val fileName = (finding.parentNode as Element).getAttribute("name")
                val line = finding.getAttribute("line")
                val column = finding.getAttribute("column")
                val rule = finding.getAttribute("source").removePrefix("detekt.")
                val severity = finding.getAttribute("severity")
                val message = finding.getAttribute("message")
                logger.lifecycle("$fileName:$line:$column: $severity: $message [$rule]")
            }
            val count = findings.length
            check(count == 0) { "Detekt found $count distinct issues across ${xmlFiles.size} reports." }
        }
    }
}
