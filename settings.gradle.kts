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

// Local dogfood: substitute Maven coords with sibling kmp-wgpu composite.
includeBuild("../kmp-wgpu") {
    dependencySubstitution {
        substitute(module("io.github.sofarnobug:kmp-wgpu")).using(project(":kmp-wgpu"))
        substitute(module("io.github.sofarnobug:kmp-wgpu-surface")).using(project(":kmp-wgpu-surface"))
    }
}
