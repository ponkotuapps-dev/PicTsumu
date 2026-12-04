import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

group = "dev.ponkotuapps.picTsumu.cliJvm"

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

// Different ComposePreferences / ComposeDialogs artifacts use identical JAR basenames.
// Keep both in thin distributions and use the same names in the generated launchers.
val distributionJarNames = configurations.runtimeClasspath.flatMap { it.incoming.artifacts.resolvedArtifacts }.map { artifacts ->
    val counts = artifacts.groupingBy { it.file.name }.eachCount()
    val names = artifacts.associate { artifact ->
        val file = artifact.file
        val name = if (counts.getValue(file.name) == 1) file.name else {
            val component = artifact.id.componentIdentifier.displayName.replace(Regex("[^A-Za-z0-9._-]"), "-")
            "${component}-${file.name}"
        }
        file to name
    }
    check(names.values.toSet().size == names.size) { "Non-unique CLI distribution JAR names: $names" }
    names
}
val distributionRuntimeDir = layout.buildDirectory.dir("distributionRuntime")
val stageDistributionRuntime = tasks.register<Sync>("stageDistributionRuntime") {
    from(configurations.runtimeClasspath) {
        eachFile { name = distributionJarNames.get().getValue(file) }
    }
    into(distributionRuntimeDir)
    inputs.property("jarNames", distributionJarNames.map { names -> names.mapKeys { it.key.absolutePath } })
    duplicatesStrategy = DuplicatesStrategy.FAIL
}
tasks.named<CreateStartScripts>("startScripts") {
    dependsOn(stageDistributionRuntime)
    classpath = files(tasks.named<Jar>("jar"), distributionJarNames.map { names ->
        names.values.map { distributionRuntimeDir.get().file(it).asFile }
    })
}
distributions.named("main") {
    contents.eachFile {
        distributionJarNames.get()[file]?.let { name = it }
    }
}
tasks.matching { it.name in setOf("distTar", "distZip", "installDist") }.configureEach {
    inputs.property("jarNames", distributionJarNames.map { names -> names.mapKeys { it.key.absolutePath } })
}

val buildDevelopmentRenderer = tasks.register<Exec>("buildDevelopmentRenderer") {
    onlyIf { System.getenv("PICTSUMU_ENGINE_CLI").isNullOrBlank() }
    workingDir(rootProject.file("renderer"))
    commandLine("cargo", "build", "-p", "pictsumu-renderer-cli")
}

tasks.named<JavaExec>("run") {
    workingDir(rootProject.projectDir)
    dependsOn(buildDevelopmentRenderer)
}

tasks.test { useJUnitPlatform(); workingDir(rootProject.projectDir); dependsOn(buildDevelopmentRenderer) }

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
                zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("META-INF/services/") }.forEach { entry ->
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
