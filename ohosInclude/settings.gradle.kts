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

include(":kmp-gltf")
project(":kmp-gltf").projectDir = file("../kmp-gltf")
project(":kmp-gltf").buildFileName = "build.ohos.gradle.kts"

include(":kmp-scene-3d-gltf")
project(":kmp-scene-3d-gltf").projectDir = file("../kmp-scene-3d-gltf")
project(":kmp-scene-3d-gltf").buildFileName = "build.ohos.gradle.kts"

includeBuild("../../kmp-draco/ohosInclude") {
    name = "kmp-draco-ohos"
    dependencySubstitution {
        substitute(module("io.github.sofarnobug:kmp-draco")).using(project(":kmp-draco"))
    }
}

includeBuild("../../kmp-wgpu/ohosInclude") {
    name = "kmp-wgpu-ohos"
    dependencySubstitution {
        substitute(module("io.github.sofarnobug:kmp-wgpu")).using(project(":kmp-wgpu"))
        substitute(module("io.github.sofarnobug:kmp-wgpu-surface")).using(project(":kmp-wgpu-surface"))
    }
}
