import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("dialogui.plugin-conventions")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun catalogLibrary(alias: String) = catalog.findLibrary(alias).orElseThrow {
    IllegalStateException("Missing library '$alias' in gradle/libs.versions.toml")
}

group = "dev.kowa.dialogui.skript"
description = "Skript addon for authoring and opening DialogUI menus from scripts."
base {
    archivesName.set("DialogUI-Skript")
}

dependencies {
    compileOnly(project(":dialogui"))
    testImplementation(project(":dialogui"))

    compileOnly(catalogLibrary("paper-api-1-21-11"))
    testImplementation(catalogLibrary("paper-api-1-21-11"))

    compileOnly(catalogLibrary("skript"))
    testImplementation(catalogLibrary("skript"))

    testImplementation(catalogLibrary("junit-jupiter"))
    testRuntimeOnly(catalogLibrary("junit-platform-launcher"))

    "paper26TestImplementation"(catalogLibrary("skript"))
    "paper26TestImplementation"(project(":dialogui"))

    addProvider("abiRuntimeClasspath", catalogLibrary("skript"))
    add("abiRuntimeClasspath", project(":dialogui"))
}

tasks.named("testPaper26") {
    dependsOn(":dialogui:jar")
}
