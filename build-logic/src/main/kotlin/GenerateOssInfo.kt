import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

abstract class GenerateOssInfo : DefaultTask() {
    @get:Input
    abstract val runtimeName: Property<String>

    @get:Input
    abstract val coordinates: ListProperty<String>

    @get:Input
    abstract val rendererTarget: Property<String>

    @get:Optional
    @get:InputFile
    abstract val linuxRenderer: RegularFileProperty

    @get:OutputDirectory
    abstract val resources: DirectoryProperty

    @get:Internal
    val offline = project.gradle.startParameter.isOffline

    @get:Internal
    abstract val projectRoot: DirectoryProperty

    @get:Inject
    abstract val processes: ExecOperations

    @get:Inject
    abstract val files: FileSystemOperations

    fun runtime(configuration: Configuration) {
        runtimeName.set(configuration.name)
        val result = configuration.incoming.resolutionResult
        val modules = project.provider {
            result.allDependencies.filterIsInstance<UnresolvedDependencyResult>().firstOrNull()?.let {
                throw it.failure
            }
            result.allComponents.mapNotNull {
                val id = it.id as? ModuleComponentIdentifier ?: return@mapNotNull null
                "${id.group}:${id.module}:${id.version}"
            }.sorted()
        }
        coordinates.set(modules)
    }

    @TaskAction
    fun generate() {
        val output = resources.get().asFile
        val android = rendererTarget.get().startsWith("android")
        val directory = if (android) output.resolve("raw") else output
        val catalogue = if (android) "gradle_dependencies.json" else "gradle-dependencies.json"
        val dependencies = temporaryDir.resolve("coordinates.txt")
        dependencies.writeText(coordinates.get().joinToString("\n"))
        files.delete { it.delete(output) }
        val python = if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
        processes.exec {
            it.workingDir = projectRoot.get().asFile
            it.commandLine(python, "scripts/generate-oss-info.py")
            it.args("--coordinates", dependencies, "--configuration", runtimeName.get())
            it.args("--output", directory.resolve(catalogue))
            if (offline) it.args("--offline")
        }
        processes.exec {
            it.workingDir = projectRoot.get().asFile
            it.commandLine(python, "scripts/generate-renderer-oss-info.py")
            it.args("--target", rendererTarget.get(), "--output", directory)
            if (offline) it.environment("CARGO_NET_OFFLINE", "true")
            if (linuxRenderer.isPresent) it.args("--linux-renderer", linuxRenderer.get().asFile)
        }
    }

    init {
        group = "build"
        val root = project.rootProject
        projectRoot.set(root.layout.projectDirectory)
        inputs.files(root.file("scripts/generate-oss-info.py"), root.file("scripts/generate-renderer-oss-info.py"))
        val manifests = root.fileTree("renderer") {
            it.include("Cargo.lock", "Cargo.toml", "*/Cargo.toml")
        }
        inputs.files(manifests)
        val vcpkg = project.providers.environmentVariable("VCPKG_ROOT").orElse(root.file("vcpkg").absolutePath)
        inputs.files(vcpkg.map { root.file("$it/installed/vcpkg/status") })
    }
}
