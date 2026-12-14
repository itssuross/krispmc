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

    runs {
        create("client") {
            client()
            jvmArguments.add("--enable-native-access=ALL-UNNAMED")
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
