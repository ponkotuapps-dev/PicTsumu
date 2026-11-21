import org.gradle.api.Plugin
import org.gradle.api.Project

/** Exposes the shared build configuration to build scripts. */
class SharedBuildConfigPlugin : Plugin<Project> {
    override fun apply(target: Project) = Unit
}
