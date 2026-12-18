import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("dialogapi.plugin-conventions")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun catalogLibrary(alias: String) = catalog.findLibrary(alias).orElseThrow {
    IllegalStateException("Missing library '$alias' in gradle/libs.versions.toml")
}

group = "dev.kowa.dialogapi.skript"
description = "Skript addon for authoring and opening DialogAPI menus from scripts."
base {
    archivesName.set("DialogAPI-Skript")
}

dependencies {
    compileOnly(project(":dialogapi"))
    testImplementation(project(":dialogapi"))

    compileOnly(catalogLibrary("paper-api-1-21-11"))
    testImplementation(catalogLibrary("paper-api-1-21-11"))

    compileOnly(catalogLibrary("skript"))
    testImplementation(catalogLibrary("skript"))

    testImplementation(catalogLibrary("junit-jupiter"))
    testRuntimeOnly(catalogLibrary("junit-platform-launcher"))

    "paper26TestImplementation"(catalogLibrary("skript"))
    "paper26TestImplementation"(project(":dialogapi"))

    addProvider("abiRuntimeClasspath", catalogLibrary("skript"))
    add("abiRuntimeClasspath", project(":dialogapi"))
}

tasks.named("testPaper26") {
    dependsOn(":dialogapi:jar")
}
