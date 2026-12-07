plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidKotlinMultiplatform)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.kotlinCompose)
}

room { schemaDirectory("$projectDir/src/schemas") }

group = "dev.ponkotuapps.picTsumu.common"

compose.resources {
    publicResClass = true
    packageOfResClass = "dev.ponkotuapps.picTsumu.common.resources"
}

kotlin {
    jvmToolchain(21)
    // Room KMP generates actual objects for the database constructors.
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    applyDefaultHierarchyTemplate()
    android {
        namespace = "dev.ponkotuapps.picTsumu.common"
        compileSdk = 37
        minSdk = 29
        androidResources.enable = true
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
                api(libs.roomRuntime)
                implementation(libs.sqliteBundled)
                implementation(libs.koinCore)
                implementation(libs.kotlinxSerializationJson)
                api(libs.kotlinxDatetime)
                implementation(libs.composeFoundation)
                implementation(libs.composeMaterial3)
                implementation("me.zhanghai.compose.preference:preference:${libs.versions.zhanghaiPreference.get()}") {
                    // AppPref owns persistence; do not introduce a beta Lifecycle runtime
                    // for the library's unused rememberPreferenceState API.
                    exclude(group = "org.jetbrains.androidx.lifecycle", module = "lifecycle-runtime-compose")
                }
                implementation(libs.anyColorPickerMaterial3)
                api(libs.composeResources)
            }
        }
        commonTest {
            kotlin.srcDir("src/commonTest/java")
            dependencies {
                implementation(libs.kotestFrameworkEngine)
                implementation(libs.kotestAssertionsCore)
            }
        }
        getByName("desktopTest") {
            dependencies {
                implementation(libs.composeUiTest)
                implementation(libs.kotlinxCoroutinesTestJvm)
                runtimeOnly(libs.kotlinxCoroutinesSwing)
                implementation(libs.mockk)
                implementation(libs.kotestRunnerJunit5)
                runtimeOnly(libs.junitPlatformLauncher)
                implementation(compose.desktop.currentOs)
            }
        }
        getByName("androidHostTest") {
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
