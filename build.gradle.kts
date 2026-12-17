import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.tasks.Jar
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService

plugins {
    java
}

val modulePaths = listOf(
    ":dialogapi",
    ":addons:DialogAPI-Skript",
    ":addons:oathbound",
    ":addons:wayfinder",
)

val toolchains = extensions.getByType<JavaToolchainService>()

tasks.register("testAll") {
    group = "verification"
    description = "Runs the Paper 1.21.11 / JDK 21 test suite for every module."
    dependsOn(modulePaths.map { "$it:test" })
}

tasks.register("testPaper26All") {
    group = "verification"
    description = "Runs the Paper 26.3 / JDK 25 test suite for every module against the universal JARs."
    dependsOn(modulePaths.map { "$it:testPaper26" })
}

val abiVerifierClasses = layout.buildDirectory.dir("abi-verifier/classes")
val compileAbiVerifier = tasks.register<JavaCompile>("compileAbiVerifier") {
    group = "verification"
    description = "Compiles the JDK 25 universal JAR ABI verifier."
    source(file("tools/abi-verifier/AbiVerifier.java"))
    classpath = files()
    destinationDirectory.set(abiVerifierClasses)
    options.encoding = "UTF-8"
    options.release.set(25)
    javaCompiler.set(toolchains.compilerFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}

tasks.register<JavaExec>("verifyAbi") {
    group = "verification"
    description = "Verifies universal JAR bytecode versions and runtime ABI references against Paper 26.3."
    dependsOn(modulePaths.map { "$it:jar" })
    dependsOn(modulePaths.map { "$it:writeAbiClasspath" })
    dependsOn(compileAbiVerifier)
    javaLauncher.set(toolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
    classpath = files(abiVerifierClasses)
    mainClass.set("dev.kowa.buildtools.AbiVerifier")
    doFirst {
        val arguments = mutableListOf<String>()
        for (modulePath in modulePaths) {
            val module = project(modulePath)
            val jarTask = module.tasks.named<Jar>("jar").get()
            val classpathFile = module.layout.buildDirectory.file("abi-verifier/abi-classpath.txt").get().asFile
            arguments += "--jar"
            arguments += jarTask.archiveFile.get().asFile.absolutePath
            arguments += "--classpath"
            arguments += classpathFile.readText()
        }
        args = arguments
    }
}

tasks.register<Sync>("stageDist") {
    group = "build"
    description = "Stages the four universal plugin JARs into dist/."
    dependsOn(modulePaths.map { "$it:jar" })
    into(layout.projectDirectory.dir("dist"))
}

gradle.projectsEvaluated {
    val stageDist = tasks.named<Sync>("stageDist").get()
    stageDist.from(project(":dialogapi").tasks.named<Jar>("jar")) {
        exclude("*-sources.jar", "*-javadoc.jar", "original-*.jar")
    }
    listOf(
        ":addons:DialogAPI-Skript",
        ":addons:oathbound",
        ":addons:wayfinder",
    ).forEach { addonPath ->
        stageDist.from(project(addonPath).tasks.named<Jar>("jar")) {
            into("addons")
            exclude("*-sources.jar", "*-javadoc.jar", "original-*.jar")
        }
    }
}
