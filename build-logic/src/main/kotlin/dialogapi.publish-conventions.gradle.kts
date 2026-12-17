plugins {
    `java-library`
    `maven-publish`
}

java {
    withSourcesJar()
    withJavadocJar()
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:none", "-quiet")
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            pom {
                name.set(project.name)
                description.set(
                    project.description
                        ?: "Reusable Paper dialog UI engine, declarative YAML menus, and multi-version resource pack host."
                )
                url.set("https://github.com/itskua/DialogAPI")
                licenses {
                    license {
                        name.set("Apache-2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        id.set("kowa")
                        name.set("kowa")
                    }
                }
                scm {
                    connection.set("scm:git:git://github.com/itskua/DialogAPI.git")
                    developerConnection.set("scm:git:ssh://github.com/itskua/DialogAPI.git")
                    url.set("https://github.com/itskua/DialogAPI")
                }
            }
        }
    }
}
