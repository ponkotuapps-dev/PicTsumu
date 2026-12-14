plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidKotlinMultiplatform)
}

room { schemaDirectory("$projectDir/src/schemas") }

group = "dev.ponkotuapps.picTsumu.common"

kotlin {
    jvmToolchain(21)
    // Room KMP generates actual objects for the database constructors.
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    applyDefaultHierarchyTemplate()
    android {
        namespace = "dev.ponkotuapps.picTsumu.common"
        compileSdk = 37
        minSdk = 29
        withHostTest {}
    }
    jvm("desktop") { testRuns["test"].executionTask.configure { useJUnitPlatform() } }
    sourceSets {
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.okhttp)
                implementation(libs.okhttpCoroutines)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        getByName("desktopMain").dependsOn(jvmSharedMain)
        commonMain {
            kotlin.srcDir("src/commonMain/java")
            kotlin.srcDir("src/buildConfig/java")
            dependencies {
                api(libs.kotlinxCoroutinesCore)
                api(libs.roomRuntime)
                implementation(libs.sqliteBundled)
                implementation(libs.koinCore)
                implementation(libs.kotlinxSerializationJson)
                api(libs.kotlinxDatetime)
            }
        }
        commonTest {
            kotlin.srcDir(rootProject.file("test-support/src/commonTest/kotlin"))
            kotlin.srcDir("src/commonTest/java")
            dependencies {
                implementation(libs.kotestFrameworkEngine)
                implementation(libs.kotestAssertionsCore)
            }
        }
        getByName("desktopTest") {
            kotlin.srcDir(rootProject.file("test-support/src/desktopTest/kotlin"))
            dependencies {
                implementation(libs.kotlinxCoroutinesTestJvm)
                runtimeOnly(libs.kotlinxCoroutinesSwing)
                implementation(libs.mockk)
                implementation(libs.kotestRunnerJunit5)
                runtimeOnly(libs.junitPlatformLauncher)
            }
        }
        getByName("androidHostTest") {
            kotlin.srcDir(rootProject.file("test-support/src/androidHostTest/kotlin"))
            dependencies {
                implementation(libs.mockk)
                implementation(libs.kotestRunnerJunit4)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    if (name == "testAndroidHostTest") useJUnit()
}

dependencies {
    add("kspAndroid", libs.roomCompiler)
    add("kspDesktop", libs.roomCompiler)
}
