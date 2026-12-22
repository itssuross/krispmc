plugins {
    java
}

val mavenGroup = providers.gradleProperty("maven_group").get()
val modVersion = providers.gradleProperty("mod_version").get()

allprojects {
    group = mavenGroup
    version = modVersion

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java")

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(25))
        }
        withSourcesJar()
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(25)
    }
}

configure(listOf(project(":fabric"), project(":neoforge"))) {
    sourceSets {
        main {
            java.srcDir(rootProject.file("common/src/main/java"))
        }
        test {
            java.srcDir(rootProject.file("common/src/test/java"))
        }
    }
}
