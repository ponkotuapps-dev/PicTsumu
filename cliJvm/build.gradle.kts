import java.util.zip.ZipFile

plugins {
    id("dev.ponkotuapps.pictsumu.shared-build-config")
    alias(libs.plugins.kotlinJvm)
    application
}

group = "dev.ponkotuapps.picTsumu.cliJvm"

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":common"))
    implementation(libs.koinCore)
    implementation(libs.okhttp)
    implementation(libs.clikt)
    implementation(libs.kotlinxSerializationJsonJvm)
    testImplementation(libs.kotestRunnerJunit5)
    testImplementation(libs.mockk)
    testImplementation(libs.kotestAssertionsCore)
    testRuntimeOnly(libs.junitPlatformLauncher)
}

application {
    mainClass = "dev.ponkotuapps.picTsumu.cliJvm.MainKt"
    applicationName = "picTsumuCli"
}

val buildDevelopmentRenderer = tasks.register<Exec>("buildDevelopmentRenderer") {
    onlyIf { System.getenv("PICTSUMU_ENGINE_CLI").isNullOrBlank() }
    workingDir(rootProject.file("renderer"))
    commandLine("cargo", "build", "-p", "pictsumu-renderer-cli")
}

val generateOssInfo = tasks.register<GenerateOssInfo>("generateOssInfo") {
    runtime(configurations.runtimeClasspath.get())
    resources.set(layout.buildDirectory.dir("generated/oss/main"))
    if (System.getProperty("os.name").startsWith("Windows")) {
        rendererTarget.set("windows")
    } else {
        rendererTarget.set("linux")
        inputs.file("/var/lib/dpkg/status")
        dependsOn(buildDevelopmentRenderer)
        val renderer = providers.environmentVariable("PICTSUMU_ENGINE_CLI")
            .filter { it.isNotBlank() }
            .orElse("renderer/target/debug/pictsumu-renderer-cli")
        linuxRenderer.set(layout.file(renderer.map { rootProject.file(it) }))
    }
}
sourceSets.main { resources.srcDir(generateOssInfo) }

tasks.named<JavaExec>("run") {
    workingDir(rootProject.projectDir)
    dependsOn(buildDevelopmentRenderer)
}

tasks.test {
    useJUnitPlatform()
    workingDir(rootProject.projectDir)
    dependsOn(buildDevelopmentRenderer)
}

// Merge service provider declarations: several runtime JARs can contribute to the same service.
val mergedServices = tasks.register("mergeFatJarServices") {
    val runtime = configurations.runtimeClasspath
    val destination = layout.buildDirectory.dir("generated/fatJarServices/META-INF/services")
    inputs.files(runtime)
    outputs.dir(destination)
    doLast {
        val services = sortedMapOf<String, MutableSet<String>>()
        runtime.get().files.filter { it.extension == "jar" }.forEach { jar ->
            ZipFile(jar).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("META-INF/services/") }
                    .forEach { entry ->
                        zip.getInputStream(entry).bufferedReader().useLines { lines ->
                            val values = services.getOrPut(entry.name.substringAfterLast('/')) { sortedSetOf() }
                            lines.map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.forEach(values::add)
                        }
                    }
            }
        }
        val dir = destination.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        services.forEach { (name, values) -> dir.resolve(name).writeText(values.joinToString("\n", postfix = "\n")) }
    }
}

val fatJar = tasks.register<Jar>("fatJar") {
    group = "build"
    description = "Build the standalone JVM CLI JAR for the current platform."
    dependsOn(mergedServices)
    archiveFileName.set("picTsumuCli-fat.jar")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest { attributes["Main-Class"] = application.mainClass.get() }
    from(sourceSets.main.get().output)
    from({ configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } }) {
        exclude("META-INF/services/**", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "META-INF/MANIFEST.MF")
    }
    from(mergedServices.map { layout.buildDirectory.dir("generated/fatJarServices") })
}

val proguard = configurations.create("proguard")
dependencies { proguard("com.guardsquare:proguard-base:7.8.0") }

// Keep the development fat JAR independent of the release metadata.
val obfuscatedClasses = layout.buildDirectory.file("proguard/cli-classes.jar")
val obfuscateCli = tasks.register<JavaExec>("obfuscateCli") {
    dependsOn(fatJar)
    classpath = proguard
    mainClass.set("proguard.ProGuard")
    maxHeapSize = "2g"
    val input = fatJar.get().archiveFile.get().asFile
    val output = obfuscatedClasses.get().asFile
    val mapping = layout.buildDirectory.file("cli-mapping.txt").get().asFile
    val rules = file("proguard-rules.pro")
    val modules = fileTree(File(System.getProperty("java.home"), "jmods")) { include("*.jmod") }
    inputs.files(input, rules, modules)
    outputs.files(output, mapping)
    args("-forceprocessing", "-injars", "'$input'(dev/ponkotuapps/**.class)")
    args("-libraryjars", "'$input'(!dev/ponkotuapps/**.class)")
    args("-outjars", "'$output'", "-printmapping", "'$mapping'")
    modules.files.sorted().forEach { args("-libraryjars", "'$it'(!**.jar;!module-info.class)") }
    args("@$rules")
}

tasks.register<Jar>("releaseJar") {
    dependsOn(obfuscateCli)
    archiveFileName.set("picTsumuCli-release.jar")
    manifest { attributes["Main-Class"] = application.mainClass.get() }
    from(zipTree(fatJar.flatMap { it.archiveFile })) {
        exclude("META-INF/MANIFEST.MF", "dev/ponkotuapps/**/*.class")
    }
    from(zipTree(obfuscatedClasses))
    providers.gradleProperty("pictsumuSymbols").orNull?.let { from(file(it).resolve("cli")) }
}
