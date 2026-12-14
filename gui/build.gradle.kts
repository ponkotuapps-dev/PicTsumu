plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidKotlinMultiplatform)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.kotlinCompose)
}

group = "dev.ponkotuapps.picTsumu.gui"

compose.resources {
    publicResClass = true
    packageOfResClass = "dev.ponkotuapps.picTsumu.common.resources"
}

kotlin {
    jvmToolchain(21)
    applyDefaultHierarchyTemplate()
    android {
        namespace = "dev.ponkotuapps.picTsumu.gui"
        compileSdk = 37
        minSdk = 29
        androidResources.enable = true
        withHostTest {}
    }
    jvm("desktop") { testRuns["test"].executionTask.configure { useJUnitPlatform() } }
    sourceSets {
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(jvmSharedMain)
        getByName("desktopMain").dependsOn(jvmSharedMain)
        commonMain {
            kotlin.srcDir("src/commonMain/java")
            dependencies {
                api(project(":common"))
                implementation(libs.koinCore)
                implementation(libs.kotlinxSerializationJson)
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
