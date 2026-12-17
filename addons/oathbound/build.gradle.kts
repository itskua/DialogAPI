import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("dialogapi.plugin-conventions")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun catalogLibrary(alias: String) = catalog.findLibrary(alias).orElseThrow {
    IllegalStateException("Missing library '$alias' in gradle/libs.versions.toml")
}

group = "dev.kowa.oathbound"
description = "Minimal full-screen SMP Class Chooser consumer plugin powered by DialogAPI."
base {
    archivesName.set("Oathbound")
}

dependencies {
    compileOnly(projects.dialogapi)
    testImplementation(projects.dialogapi)

    compileOnly(catalogLibrary("paper-api-1-21-11"))
    testImplementation(catalogLibrary("paper-api-1-21-11"))

    testImplementation(catalogLibrary("nexo"))

    testImplementation(catalogLibrary("junit-jupiter"))
    testRuntimeOnly(catalogLibrary("junit-platform-launcher"))

    "paper26TestImplementation"(catalogLibrary("nexo"))
    "paper26TestImplementation"(projects.dialogapi)

    add("abiRuntimeClasspath", projects.dialogapi)
}

tasks.named("testPaper26") {
    dependsOn(":dialogapi:jar")
}
