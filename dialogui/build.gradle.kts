import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("dialogui.plugin-conventions")
    id("dialogui.publish-conventions")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun catalogLibrary(alias: String) = catalog.findLibrary(alias).orElseThrow {
    IllegalStateException("Missing library '$alias' in gradle/libs.versions.toml")
}

group = "dev.kowa.dialogui"
description = "Reusable Paper dialog UI engine, declarative YAML menus, and multi-version resource pack host."
base {
    archivesName.set("DialogUI")
}

dependencies {
    compileOnly(catalogLibrary("paper-api-1-21-11"))
    compileOnly(catalogLibrary("nexo"))

    testImplementation(catalogLibrary("paper-api-1-21-11"))
    testImplementation(catalogLibrary("nexo"))
    testImplementation(catalogLibrary("junit-jupiter"))
    testRuntimeOnly(catalogLibrary("junit-platform-launcher"))

    "paper26TestImplementation"(catalogLibrary("nexo"))
    addProvider("abiRuntimeClasspath", catalogLibrary("nexo"))
}
