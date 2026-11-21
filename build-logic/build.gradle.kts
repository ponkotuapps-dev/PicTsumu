plugins {
    `java-gradle-plugin`
    kotlin("jvm") version "2.4.21"
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

kotlin.sourceSets.main {
    kotlin.srcDir("../common/src/buildConfig/java")
}

gradlePlugin {
    plugins {
        create("sharedBuildConfig") {
            id = "dev.ponkotuapps.pictsumu.shared-build-config"
            implementationClass = "SharedBuildConfigPlugin"
        }
    }
}
