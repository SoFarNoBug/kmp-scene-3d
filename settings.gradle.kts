pluginManagement {
    repositories {
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/gradle-plugins/") }
        maven { url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/") }
        mavenLocal()
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
        maven { url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/") }
        mavenLocal()
        google()
        mavenCentral()
    }
}

rootProject.name = "kmp-scene-3d"
include(":kmp-scene-3d")
include(":kmp-gltf")
include(":kmp-scene-3d-gltf")

// Local dogfood: substitute Maven coords with sibling composites.
includeBuild("../kmp-wgpu") {
    dependencySubstitution {
        substitute(module("io.github.sofarnobug:kmp-wgpu")).using(project(":kmp-wgpu"))
        substitute(module("io.github.sofarnobug:kmp-wgpu-surface")).using(project(":kmp-wgpu-surface"))
    }
}
includeBuild("../kmp-draco") {
    dependencySubstitution {
        substitute(module("io.github.sofarnobug:kmp-draco")).using(project(":kmp-draco"))
    }
}
