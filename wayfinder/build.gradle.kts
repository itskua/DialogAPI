plugins {
    java
}

val modVersion = property("mod.version") as String
val paperVersion = property("paper.version") as String
val apiVersion = property("api.version") as String
val nexoVersion = property("nexo.version") as String
val junitVersion = property("junit.version") as String
val junitPlatformVersion = property("junit.platform.version") as String

group = "dev.kowa.wayfinder"
version = "$modVersion+${sc.current.version}"
base {
    archivesName.set("Wayfinder")
}

val requiredJava = if (sc.current.parsed >= "26.0") 25 else 21

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(requiredJava))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(requiredJava)
}

tasks.processResources {
    filesMatching("plugin.yml") {
        expand(
            "apiVersion" to apiVersion,
            "pluginVersion" to modVersion,
        )
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.withType<Jar>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.nexomc.com/releases")
}

dependencies {
    compileOnly(project(":dialogapi:${sc.current.project}"))
    testImplementation(project(":dialogapi:${sc.current.project}"))

    compileOnly("io.papermc.paper:paper-api:$paperVersion")
    testImplementation("io.papermc.paper:paper-api:$paperVersion")

    testImplementation("com.nexomc:nexo:$nexoVersion") {
        exclude(group = "dev.triumphteam", module = "triumph-gui")
    }

    testImplementation("org.junit.jupiter:junit-jupiter:$junitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:$junitPlatformVersion")
}
