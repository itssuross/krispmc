plugins {
    id("net.fabricmc.fabric-loom") version "1.20.2"
}

val minecraftVersion = providers.gradleProperty("minecraft_version").get()
val loaderVersion = providers.gradleProperty("loader_version").get()
val archivesBaseName = providers.gradleProperty("archives_base_name").get()

base {
    archivesName.set("$archivesBaseName-fabric")
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")
    implementation(project(":core"))
}

loom {
    runs {
        named("client") {
            vmArgs("--enable-native-access=ALL-UNNAMED")
            listOf("krispmc.disabled", "krispmc.sdk", "krispmc.sdk.path").forEach { prop ->
                val value = System.getProperty(prop)
                if (value != null) {
                    vmArgs("-D$prop=$value")
                }
            }
        }
    }
}

tasks.jar {
    dependsOn(":core:classes")
    from(project(":core").sourceSets.main.get().output)
}

tasks.processResources {
    inputs.property("version", project.version)
    inputs.property("minecraft_version", minecraftVersion)
    inputs.property("loader_version", loaderVersion)

    filesMatching("fabric.mod.json") {
        expand(
            "version" to project.version,
            "minecraft_version" to minecraftVersion,
            "loader_version" to loaderVersion
        )
    }
}
