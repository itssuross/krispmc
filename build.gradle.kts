import java.util.zip.ZipFile
import javax.inject.Inject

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

val stageRuntimeJars = tasks.register<StageRuntimeJars>("stageRuntimeJars") {
    dependsOn(":fabric:test", ":neoforge:test")
    destination.set(layout.buildDirectory.dir("ci/runtime-jars"))
    // Always clear stray files in the upload directory, even when the inputs haven't changed.
    outputs.upToDateWhen { false }
}

configure(listOf(project(":fabric"), project(":neoforge"))) {
    val loader = name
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

    val archive = runtimeJar.flatMap { it.archiveFile }
    stageRuntimeJars.configure {
        val input = if (loader == "fabric") fabricJar else neoforgeJar
        input.set(archive)
    }

    tasks.test {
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

abstract class StageRuntimeJars @Inject constructor(private val files: FileSystemOperations) : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val fabricJar: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val neoforgeJar: RegularFileProperty

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @TaskAction
    fun stage() {
        val fabric = fabricJar.get().asFile
        val neoforge = neoforgeJar.get().asFile
        check(!fabric.name.equals(neoforge.name, ignoreCase = true)) {
            "Runtime JARs must have distinct artifact filenames: $fabric and $neoforge"
        }
        verifyRuntimeJar(fabric, "fabric.mod.json", "dev/krispmc/fabric/KrispPreLaunch.class")
        verifyRuntimeJar(neoforge, "META-INF/neoforge.mods.toml", "dev/krispmc/neoforge/KrispNeoForgeMod.class")

        // Sync removes any previous staging files without rebuilding or modifying either JAR.
        files.sync {
            from(fabric, neoforge)
            into(destination)
        }
    }

    private fun verifyRuntimeJar(archive: File, metadata: String, entrypoint: String) {
        ZipFile(archive).use { jar ->
            check(jar.getEntry(metadata) != null && jar.getEntry(entrypoint) != null) {
                "$archive is not a runtime JAR: expected $metadata and $entrypoint"
            }
        }
    }
}
