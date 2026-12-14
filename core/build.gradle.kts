plugins {
    `java-library`
}

val junitVersion = providers.gradleProperty("junit_version").get()
val nativesDir = layout.buildDirectory.dir("krispmc-natives")

dependencies {
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val fetchNatives = tasks.register<Exec>("fetchNatives") {
    group = "build"
    description = "Fetch signed arm64 KosmicKrisp and Vulkan Loader binaries from LunarG macOS SDK."
    workingDir = rootProject.projectDir
    commandLine("bash", rootProject.file("scripts/fetch-kosmickrisp.sh").absolutePath, nativesDir.get().asFile.absolutePath)
    outputs.dir(nativesDir)
}

sourceSets {
    main {
        resources {
            srcDir(nativesDir)
        }
    }
}

tasks.processResources {
    dependsOn(fetchNatives)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
