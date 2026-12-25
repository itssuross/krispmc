package dev.krispmc.client;

import dev.krispmc.core.KrispBootstrap;
import dev.krispmc.core.KrispNativeEnv;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.lwjgl.system.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static dev.krispmc.core.KrispBootstrap.ENV_VK_DRIVER_FILES;
import static dev.krispmc.core.KrispBootstrap.ENV_VK_ICD_FILENAMES;
import static dev.krispmc.core.KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP;
import static dev.krispmc.core.KrispExtractor.ICD_JSON;
import static dev.krispmc.core.KrispExtractor.LIB_VULKAN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public abstract class InstanceConfigTest {
    private static final Path CONFIG_FILE = Path.of("config", "krispmc.properties");
    private static final Path SDK_ICD = Path.of("share", "vulkan", "icd.d", ICD_JSON);
    private static final Path SDK_LOADER = Path.of("lib", LIB_VULKAN);
    private static final Path CACHE = Path.of(".cache", "krispmc");
    private static final String DISABLED = "disabled=true\n";
    private static final String PREVIOUS_PROPERTY = "existing-vulkan-property";
    private static final String PREVIOUS_LWJGL = "existing-lwjgl-configuration";
    private static final String PREVIOUS_DRIVER_FILES = "existing-driver-files";
    private static final String PREVIOUS_ICD_FILENAMES = "existing-icd-filenames";

    protected abstract void selectGameDirectory(Path gameDir);

    protected abstract void invokeHook();

    enum Scenario {
        INSTANCE_DISABLED,
        INSTANCE_SDK,
        INSTANCE_FILE_MISSING,
        JVM_DISABLED,
        JVM_ENABLED_AND_SDK_OVERRIDE,
        INSTANCE_PATH_UNAVAILABLE
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Scenario.class)
    void usesSelectedInstanceAtEarlyHook(Scenario scenario, @TempDir Path root) throws Exception {
        Path cwd = Files.createDirectory(root.resolve("cwd"));
        Path instance = Files.createDirectory(root.resolve("instance"));
        Path home = Files.createDirectory(root.resolve("home"));
        Path cwdSdk = createSdk(root.resolve("cwd-sdk"));
        Path instanceSdk = createSdk(root.resolve("instance-sdk"));
        Path jvmSdk = createSdk(root.resolve("jvm-sdk"));
        String cwdConfig = switch (scenario) {
            case INSTANCE_SDK, INSTANCE_FILE_MISSING -> DISABLED;
            default -> sdkConfig(cwdSdk);
        };
        String instanceConfig = switch (scenario) {
            case INSTANCE_DISABLED -> DISABLED;
            case JVM_ENABLED_AND_SDK_OVERRIDE -> DISABLED + sdkConfig(instanceSdk);
            case INSTANCE_SDK, JVM_DISABLED -> sdkConfig(instanceSdk);
            case INSTANCE_FILE_MISSING, INSTANCE_PATH_UNAVAILABLE -> null;
        };
        writeFixture(cwd.resolve(CONFIG_FILE), cwdConfig);
        if (instanceConfig != null) {
            writeFixture(instance.resolve(CONFIG_FILE), instanceConfig);
        }

        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED",
                "-Duser.home=" + home,
                "-Djava.io.tmpdir=" + home,
                "-D" + LWJGL_VULKAN_LIBNAME_PROP + "=" + PREVIOUS_PROPERTY));
        switch (scenario) {
            case JVM_DISABLED -> command.add("-Dkrispmc.disabled=true");
            case JVM_ENABLED_AND_SDK_OVERRIDE -> {
                command.add("-Dkrispmc.disabled=false");
                command.add("-Dkrispmc.sdk.path=" + jvmSdk);
            }
            default -> {
            }
        }
        command.addAll(List.of("-cp", System.getProperty("krispmc.testClasspath"),
                InstanceConfigTest.class.getName(), getClass().getName(), scenario.name(), root.toString()));

        // A real subprocess gives the hook a different CWD and fresh loader/bootstrap state.
        Path output = root.resolve("hook.log");
        ProcessBuilder launcher = new ProcessBuilder(command)
                .directory(cwd.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile());
        launcher.environment().put(ENV_VK_DRIVER_FILES, PREVIOUS_DRIVER_FILES);
        launcher.environment().put(ENV_VK_ICD_FILENAMES, PREVIOUS_ICD_FILENAMES);
        Process child = launcher.start();
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS), "Early hook subprocess timed out");
            String log = Files.readString(output);
            assertEquals(0, child.exitValue(), log);
            if (scenario == Scenario.INSTANCE_PATH_UNAVAILABLE) {
                assertTrue(log.contains("absolute instance config directory"), log);
            }
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        }
        assertEquals(cwdConfig, Files.readString(cwd.resolve(CONFIG_FILE)));
        if (instanceConfig == null) {
            assertFalse(Files.exists(instance.resolve(CONFIG_FILE)));
        } else {
            assertEquals(instanceConfig, Files.readString(instance.resolve(CONFIG_FILE)));
        }
    }

    public static void main(String[] args) throws Exception {
        InstanceConfigTest test = (InstanceConfigTest) Class.forName(args[0]).getConstructor().newInstance();
        Scenario scenario = Scenario.valueOf(args[1]);
        Path root = Path.of(args[2]);
        Path cwd = root.resolve("cwd");
        Path instance = root.resolve("instance");
        Path home = root.resolve("home");
        assertEquals(cwd.toRealPath(), Path.of("").toRealPath());
        assertNotEquals(cwd.toRealPath(), instance.toRealPath());

        // No Vulkan library is loaded: only exercise the early hook and its bootstrap state.
        System.setProperty("os.name", "Mac OS X");
        System.setProperty("os.arch", "aarch64");
        System.setProperty("os.version", "26.0");
        Configuration.VULKAN_LIBRARY_NAME.set(PREVIOUS_LWJGL);
        if (scenario != Scenario.INSTANCE_PATH_UNAVAILABLE) {
            test.selectGameDirectory(instance);
        }
        test.invokeHook();

        switch (scenario) {
            case INSTANCE_DISABLED, JVM_DISABLED, INSTANCE_PATH_UNAVAILABLE -> {
                assertFalse(KrispBootstrap.isActive(), "The hook must leave KrispMC inactive");
                assertOverrides(PREVIOUS_PROPERTY, PREVIOUS_LWJGL, PREVIOUS_DRIVER_FILES, PREVIOUS_ICD_FILENAMES);
                assertNoExtraction(home);
            }
            case INSTANCE_SDK, JVM_ENABLED_AND_SDK_OVERRIDE -> {
                Path sdk = root.resolve(scenario == Scenario.INSTANCE_SDK ? "instance-sdk" : "jvm-sdk");
                assertActive(sdk.resolve(SDK_LOADER), sdk.resolve(SDK_ICD));
                assertNoExtraction(home);
            }
            case INSTANCE_FILE_MISSING -> {
                assertTrue(KrispBootstrap.isActive(), "Missing instance config must use defaults, not CWD config");
                Path loader = Path.of(System.getProperty(LWJGL_VULKAN_LIBNAME_PROP));
                assertTrue(loader.startsWith(home.resolve(CACHE)));
                assertActive(loader, loader.resolveSibling(ICD_JSON));
            }
        }
    }

    private static void assertActive(Path loader, Path icd) {
        assertTrue(KrispBootstrap.isActive(), "The hook must activate KrispMC");
        assertTrue(Files.isRegularFile(loader), "Expected Vulkan loader: " + loader);
        assertTrue(Files.isRegularFile(icd), "Expected ICD manifest: " + icd);
        assertOverrides(loader.toString(), loader.toString(), icd.toString(), icd.toString());
    }

    private static void assertOverrides(String property, String lwjgl, String drivers, String icds) {
        assertEquals(property, System.getProperty(LWJGL_VULKAN_LIBNAME_PROP));
        assertEquals(lwjgl, Configuration.VULKAN_LIBRARY_NAME.get());
        assertEquals(drivers, KrispNativeEnv.getenv(ENV_VK_DRIVER_FILES));
        assertEquals(icds, KrispNativeEnv.getenv(ENV_VK_ICD_FILENAMES));
    }

    private static void assertNoExtraction(Path home) {
        assertFalse(Files.exists(home.resolve(CACHE)));
        assertFalse(Files.exists(home.resolve("krispmc-cache")));
    }

    private static Path createSdk(Path sdk) throws IOException {
        writeFixture(sdk.resolve(SDK_LOADER), "loader fixture; never loaded");
        writeFixture(sdk.resolve(SDK_ICD), "{}");
        return sdk;
    }

    private static String sdkConfig(Path sdk) {
        return "sdk=true\nsdk.path=" + sdk.toString().replace("\\", "\\\\") + "\n";
    }

    private static void writeFixture(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
