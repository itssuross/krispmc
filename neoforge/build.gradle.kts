plugins {
    id("net.neoforged.moddev") version "2.0.150"
}

val neoforgeVersion = providers.gradleProperty("neoforge_version").get()
val archivesBaseName = providers.gradleProperty("archives_base_name").get()
val junitVersion = providers.gradleProperty("junit_version").get()

base {
    archivesName.set("$archivesBaseName-neoforge")
}

neoForge {
    version = neoforgeVersion

    mods {
        create("krispmc") {
            sourceSet(sourceSets.main.get())
            sourceSet(project(":core").sourceSets.main.get())
        }
    }

    runs {
        create("client") {
            client()
            loadedMods.add(mods.named("krispmc"))
            jvmArguments.add("--enable-native-access=ALL-UNNAMED")
            jvmArguments.add("--enable-native-access=krispmc")
            listOf("krispmc.disabled", "krispmc.sdk", "krispmc.sdk.path").forEach { prop ->
                val value = System.getProperty(prop)
                if (value != null) {
                    systemProperty(prop, value)
                }
            }
        }
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val java25Launcher = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<JavaExec>().configureEach {
    javaLauncher.set(java25Launcher)
}

tasks.named("downloadAssets") {
    val execProp = javaClass.methods.firstOrNull { it.name == "getJavaExecutable" && it.parameterCount == 0 }?.invoke(this)
    when (execProp) {
        is org.gradle.api.file.RegularFileProperty -> execProp.set(java25Launcher.map { it.executablePath })
        is org.gradle.api.provider.Property<*> -> {
            @Suppress("UNCHECKED_CAST")
            (execProp as org.gradle.api.provider.Property<String>).set(java25Launcher.map { it.executablePath.asFile.absolutePath })
        }
    }
}

tasks.processResources {
    inputs.property("mod_version", project.version)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand("mod_version" to project.version)
    }
}

tasks.jar {
    dependsOn(":core:classes", ":core:fetchNatives")
    from(project(":core").sourceSets.main.get().output)
    from(rootProject.layout.projectDirectory.file("LICENSE"))
    from(project(":core").layout.buildDirectory.file("krispmc-natives/natives/macos-arm64/THIRD_PARTY_NOTICES.md"))
}

tasks.test {
    dependsOn(tasks.jar)
    useJUnitPlatform()
    systemProperty("krispmc.jar", tasks.jar.get().archiveFile.get().asFile.absolutePath)
}
