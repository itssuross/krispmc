plugins {
    `java-library`
}

val junitVersion = providers.gradleProperty("junit_version").get()
val vulkanSdkVersion = providers.gradleProperty("vulkan_sdk_version").get()
val fetchNativesScript = rootProject.layout.projectDirectory.file("scripts/fetch-kosmickrisp.sh")
val vulkanSdkChecksums = rootProject.layout.projectDirectory.file("scripts/vulkan-sdk-macos.sha256")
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
    commandLine("bash", fetchNativesScript.asFile.absolutePath, nativesDir.get().asFile.absolutePath)
    environment("VULKAN_SDK_VERSION", vulkanSdkVersion)
    inputs.property("vulkanSdkVersion", vulkanSdkVersion)
    inputs.file(fetchNativesScript).withPathSensitivity(PathSensitivity.NONE)
    inputs.file(vulkanSdkChecksums).withPathSensitivity(PathSensitivity.NONE)
    outputs.dir(nativesDir)
    outputs.file(layout.buildDirectory.file("krispmc-natives.sdk-cache"))
}

val testFetchNatives = tasks.register<Exec>("testFetchNatives") {
    group = "verification"
    description = "Test SDK selection and native cache behavior with local fixtures."
    commandLine("bash", rootProject.file("scripts/test-fetch-kosmickrisp.sh").absolutePath)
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
    dependsOn(testFetchNatives)
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
