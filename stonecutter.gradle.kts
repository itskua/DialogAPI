import org.gradle.api.tasks.Sync

plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "1.21.11"

tasks.register("chiseledTest") {
    group = "verification"
    description = "Runs the test suite for every Stonecutter version node."
    dependsOn(stonecutter.tasks.names("test"))
}

tasks.register("chiseledBuild") {
    group = "build"
    description = "Builds every Stonecutter version node."
    dependsOn(stonecutter.tasks.names("build"))
}

tasks.register<Sync>("stageDist") {
    group = "build"
    description = "Stages all built versioned plugin JARs into dist/."
    dependsOn("chiseledBuild")
    into(layout.projectDirectory.dir("dist"))
    stonecutter.tree.nodes.forEach { node ->
        from(node.location.resolve("build/libs").toFile()) {
            include("*.jar")
            exclude("*-sources.jar", "*-javadoc.jar", "original-*.jar")
        }
    }
}
