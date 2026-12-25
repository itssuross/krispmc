plugins {
    java
}

val mavenGroup = providers.gradleProperty("maven_group").get()
val modVersion = providers.gradleProperty("mod_version").get()
val vulkanSdkVersion = providers.gradleProperty("vulkan_sdk_version").get()
val nativeLicenses = layout.projectDirectory.dir("licenses/vulkan-sdk/$vulkanSdkVersion")
val projectLicense = layout.projectDirectory.file("LICENSE")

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
            resources.srcDir(rootProject.file("common/src/test/resources"))
        }
    }

    val runtimeJar = tasks.named<Jar>("jar") {
        dependsOn(":core:classes")
        from(project(":core").sourceSets.main.get().output)
        from(projectLicense)
        // Treat the reviewed material as required, even if tests are not run.
        inputs.dir(nativeLicenses).withPathSensitivity(PathSensitivity.RELATIVE)
        from(nativeLicenses)
    }

    tasks.test {
        val archive = runtimeJar.flatMap { it.archiveFile }
        inputs.file(archive).withPathSensitivity(PathSensitivity.NONE)
        inputs.file(projectLicense).withPathSensitivity(PathSensitivity.NONE)
        useJUnitPlatform()
        systemProperty("krispmc.jar", archive.get().asFile.absolutePath)
        systemProperty("krispmc.projectLicense", projectLicense.asFile.absolutePath)
        doFirst {
            systemProperty("krispmc.testClasspath", classpath.asPath)
        }
    }
}
