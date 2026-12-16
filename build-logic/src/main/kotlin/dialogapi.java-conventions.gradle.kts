import java.io.File
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar

plugins {
    java
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun catalogLibrary(alias: String) = catalog.findLibrary(alias).orElseThrow {
    IllegalStateException("Missing library '$alias' in gradle/libs.versions.toml")
}

val paper26Version = catalog.findVersion("paper-26-3").orElseThrow {
    IllegalStateException("Missing version 'paper-26-3' in gradle/libs.versions.toml")
}.requiredVersion

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.withType<Jar>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

configurations.configureEach {
    exclude(group = "dev.triumphteam", module = "triumph-gui")
}

val testSourceSet = extensions.getByType<SourceSetContainer>().named("test").get()

tasks.named<Test>("test") {
    useJUnitPlatform()
}

val paper26TestImplementation = configurations.create("paper26TestImplementation") {
    isCanBeConsumed = false
    isCanBeResolved = false
    description = "Dependencies used only by the Paper 26.3 dual-runtime test task."
}

val paper26TestRuntimeClasspath = configurations.create("paper26TestRuntimeClasspath") {
    isCanBeConsumed = false
    isCanBeResolved = true
    extendsFrom(paper26TestImplementation)
    description = "Isolated runtime classpath for the Paper 26.3 dual-runtime test task."
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
    resolutionStrategy {
        force("io.papermc.paper:paper-api:$paper26Version")
    }
}

val abiRuntimeClasspath = configurations.create("abiRuntimeClasspath") {
    isCanBeConsumed = false
    isCanBeResolved = true
    description = "Target Paper 26.3 runtime classpath used by the ABI verifier."
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
    resolutionStrategy {
        force("io.papermc.paper:paper-api:$paper26Version")
    }
}

dependencies {
    addProvider("paper26TestImplementation", catalogLibrary("paper-api-26-3"))
    addProvider("paper26TestImplementation", catalogLibrary("junit-jupiter"))
    addProvider("paper26TestRuntimeClasspath", catalogLibrary("junit-platform-launcher"))
    addProvider("abiRuntimeClasspath", catalogLibrary("paper-api-26-3"))

    // Test the exact compiled universal Java 21 JAR rather than sourceSets.main.output.
    add("paper26TestRuntimeClasspath", files(tasks.named("jar")))
}

tasks.register<Test>("testPaper26") {
    group = "verification"
    description = "Runs the test suite on JDK 25 against the compiled universal Java 21 JAR and Paper 26.3."
    useJUnitPlatform()
    testClassesDirs = testSourceSet.output.classesDirs
    classpath = files(paper26TestRuntimeClasspath, testSourceSet.output)
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
    dependsOn(tasks.named("jar"), tasks.named("testClasses"))
    reports {
        html.outputLocation.set(layout.buildDirectory.dir("reports/tests/testPaper26"))
        junitXml.outputLocation.set(layout.buildDirectory.dir("test-results/testPaper26"))
    }
    binaryResultsDirectory.set(layout.buildDirectory.dir("test-results/testPaper26/binary"))
}

val abiClasspathFile = layout.buildDirectory.file("abi-verifier/abi-classpath.txt")
val abiRuntimeFiles = configurations.getByName("abiRuntimeClasspath")
tasks.register("writeAbiClasspath") {
    group = "verification"
    description = "Resolves the Paper 26.3 ABI verification classpath for verifyAbi."
    inputs.files(abiRuntimeFiles)
    outputs.file(abiClasspathFile)
    doLast {
        val target = abiClasspathFile.get().asFile
        target.parentFile.mkdirs()
        target.writeText(abiRuntimeFiles.files.joinToString(File.pathSeparator) { it.absolutePath })
    }
}
