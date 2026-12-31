plugins {
    kotlin("multiplatform")
    id("com.android.library")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        }
    }

    ohosArm64 {
        val main by compilations.getting
        val ohosImage by main.cinterops.creating {
            defFile(project.file("src/ohosArm64Main/cinterop/ohosImage.def"))
            includeDirs(project.file("src/ohosArm64Main/cinterop/include"))
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation("io.github.sofarnobug:kmp-draco:0.4.0")
            }
        }
        val androidMain by getting
        val ohosArm64Main by getting
    }
}

android {
    namespace = "com.jlj.kmp.gltf"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        minSdk = 21
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}
