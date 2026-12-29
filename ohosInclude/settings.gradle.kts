/**
 * Ohos / KBA composite for KuiklyScene3d `settings.ohos` includeBuild.
 * Main settings has no ohosArm64; this directory loads build.ohos.gradle.kts.
 */
pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
        mavenLocal()
        maven { url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/") }
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        mavenLocal()
        maven { url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/") }
    }
}

rootProject.name = "kmp-scene-3d-ohos"

include(":kmp-scene-3d")
project(":kmp-scene-3d").projectDir = file("../kmp-scene-3d")
project(":kmp-scene-3d").buildFileName = "build.ohos.gradle.kts"
