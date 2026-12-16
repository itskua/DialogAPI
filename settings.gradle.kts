pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.kikugie.dev/releases")
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("dev.kikugie.stonecutter") version "0.10.1"
}

rootProject.name = "DialogAPI"

stonecutter {
    create(rootProject) {
        branch("dialogapi") {
            versions("1.21.11", "26.3")
        }
        branch("oathbound") {
            versions("1.21.11", "26.3")
        }
        branch("wayfinder") {
            versions("1.21.11", "26.3")
        }
        branch("DialogAPI-Skript") {
            versions("1.21.11", "26.3")
        }
    }
}
