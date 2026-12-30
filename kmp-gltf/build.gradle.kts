import com.vanniktech.maven.publish.SonatypeHost

plugins {
    kotlin("multiplatform")
    id("com.android.library")
    id("com.vanniktech.maven.publish")
}

val mavenVersion: String = findProperty("mavenVersion") as? String
    ?: findProperty("MAVEN_VERSION") as? String
    ?: "0.4.0"
val groupId: String = findProperty("groupId") as? String
    ?: findProperty("GROUP_ID") as? String
    ?: "io.github.sofarnobug"

group = groupId
version = mavenVersion

kotlin {
    androidTarget {
        compilations.all {
            kotlinOptions {
                jvmTarget = "1.8"
            }
        }
        publishLibraryVariants("release")
    }

    js(IR) {
        browser()
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        val commonMain by getting {
            dependencies {
                // ADR 0006: hard-depend kmp-draco (0.4 / Draco.mesh.decode)
                implementation("io.github.sofarnobug:kmp-draco:0.4.0")
            }
        }
        val androidMain by getting
        val jsMain by getting
        val iosArm64Main by getting
        val iosSimulatorArm64Main by getting
        val iosMain by creating {
            dependsOn(commonMain)
            iosArm64Main.dependsOn(this)
            iosSimulatorArm64Main.dependsOn(this)
        }
    }
}

android {
    namespace = "com.jlj.kmp.gltf"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }
    buildToolsVersion = "36.0.0"
    defaultConfig {
        minSdk = 21
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

// ADR 0007：对外主坐标为 kmp-scene-3d-gltf；本模块默认不推中央仓。
// 过渡 deprecated 别名：-PpublishDeprecatedKmpGltf=true
mavenPublishing {
    coordinates(groupId, "kmp-gltf", project.version.toString())
    publishToMavenCentral(SonatypeHost.CENTRAL_PORTAL, automaticRelease = true)
    if (findProperty("skipSign") != "true" && System.getenv("SKIP_SIGN") != "1") {
        signAllPublications()
    }
    pom {
        name.set("kmp-gltf (deprecated)")
        description.set(
            "DEPRECATED (ADR 0007): depend on kmp-scene-3d-gltf. Internal IR only.",
        )
        url.set("https://github.com/SoFarNoBug/kmp-scene-3d")
        licenses {
            license {
                name.set("MIT")
                url.set("https://opensource.org/licenses/MIT")
            }
        }
        developers {
            developer {
                id.set("sofarnobug")
                name.set("SoFarNoBug")
            }
        }
        scm {
            url.set("https://github.com/SoFarNoBug/kmp-scene-3d")
        }
    }
}

tasks.matching { it.name.startsWith("publish") && it.name.contains("Maven") }.configureEach {
    onlyIf {
        findProperty("publishDeprecatedKmpGltf") == "true"
    }
}
