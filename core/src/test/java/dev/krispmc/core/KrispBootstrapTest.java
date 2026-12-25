package dev.krispmc.core;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.lwjgl.system.Configuration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static dev.krispmc.core.KrispBootstrap.ENV_VK_DRIVER_FILES;
import static dev.krispmc.core.KrispBootstrap.ENV_VK_ICD_FILENAMES;
import static dev.krispmc.core.KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class KrispBootstrapTest {
    private static final String CONFIG_FILE = "krispmc.properties";
    private static final String MALFORMED = "sdk.path=\\uNOTA\n";
    private static final String SDK_CONFIG = "sdk= TrUe\nsdk.path=";
    private static final String APPLY_FAILURE = "injected apply failure";
    private static final String RESTORE_FAILURE = "injected property restoration failure";
    private static final Overrides ORIGINAL = new Overrides("previous-drivers", "", "previous-property", "previous-lwjgl");
    private static final Overrides ABSENT = new Overrides(null, null, null, null);

    enum Scenario {
        MISSING_CONFIG, VALID_CONFIG, JVM_PRECEDENCE,
        MALFORMED, INVALID_DISABLED, INVALID_SDK, UNREADABLE, DIRECTORY_AS_CONFIG,
        JVM_DISABLED_MALFORMED, UNSUPPORTED_MALFORMED, FILE_DISABLED,
        NATIVE_DEFAULT, NATIVE_DENIED,
        LWJGL_SNAPSHOT_FAILED, MISSING_SDK, UNREADABLE_SDK_LOADER, UNREADABLE_SDK_ICD,
        PROPERTY_MUTATES_THEN_THROWS, ROLLBACK_RETRY, ROLLBACK_ABSENT, ROLLBACK_INCOMPLETE,
        ROLLBACK_UNEXPECTED_ERROR, REPEATED_SUCCESS
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Scenario.class)
    void bootstrapsInFreshJvm(Scenario scenario, @TempDir Path root) throws Exception {
        Path directory = Files.createDirectory(root.resolve("config"));
        Path sdk = createSdk(root.resolve("sdk"));
        Path file = directory.resolve(CONFIG_FILE);
        String sdkConfig = SDK_CONFIG + sdk + "\n";
        switch (scenario) {
            case MISSING_CONFIG -> { }
            case MALFORMED, JVM_DISABLED_MALFORMED, UNSUPPORTED_MALFORMED -> Files.writeString(file, MALFORMED);
            case INVALID_DISABLED -> Files.writeString(file, "disabled=treu\n" + sdkConfig);
            case INVALID_SDK -> Files.writeString(file, "sdk=maybe\nsdk.path=" + sdk + "\n");
            case FILE_DISABLED -> Files.writeString(file, "disabled= TRUE\n" + sdkConfig);
            case JVM_PRECEDENCE -> Files.writeString(file, "krispmc.disabled=invalid\nsdk.path=/invalid/path\n");
            case DIRECTORY_AS_CONFIG -> Files.createDirectory(file);
            case UNREADABLE -> {
                Files.writeString(file, sdkConfig);
                makeUnreadable(file);
            }
            case MISSING_SDK -> Files.writeString(file, SDK_CONFIG + root.resolve("missing") + "\n");
            default -> Files.writeString(file, sdkConfig);
        }
        if (scenario == Scenario.UNREADABLE_SDK_LOADER) {
            makeUnreadable(sdk.resolve("lib").resolve(KrispExtractor.LIB_VULKAN));
        } else if (scenario == Scenario.UNREADABLE_SDK_ICD) {
            makeUnreadable(sdk.resolve("share/vulkan/icd.d").resolve(KrispExtractor.ICD_JSON));
        }

        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Duser.home=" + root, "-Djava.io.tmpdir=" + root,
                "-Dos.name=Mac OS X", "-Dos.arch=aarch64", "-Dos.version=26.0"));
        boolean skipNative = switch (scenario) {
            case JVM_DISABLED_MALFORMED, UNSUPPORTED_MALFORMED, FILE_DISABLED,
                    MALFORMED, INVALID_DISABLED, INVALID_SDK, UNREADABLE, DIRECTORY_AS_CONFIG -> true;
            default -> false;
        };
        if (scenario != Scenario.NATIVE_DEFAULT) {
            command.add("--illegal-native-access=deny");
            if (!skipNative && scenario != Scenario.NATIVE_DENIED) {
                command.add("--enable-native-access=ALL-UNNAMED");
            }
        }
        if (skipNative) {
            command.add("-Xlog:class+init=info");
        }
        switch (scenario) {
            case JVM_DISABLED_MALFORMED -> command.add("-Dkrispmc.disabled= true ");
            case UNSUPPORTED_MALFORMED -> command.add("-Dos.version=25.0");
            case JVM_PRECEDENCE -> {
                command.add("-Dkrispmc.disabled=false");
                command.add("-Dkrispmc.sdk.path=" + sdk);
            }
            default -> { }
        }
        command.addAll(List.of("-cp", System.getProperty("krispmc.testClasspath"),
                getClass().getName(), scenario.name(), root.toString()));

        Path output = root.resolve("bootstrap.log");
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile())
                .redirectErrorStream(true).redirectOutput(output.toFile());
        if (scenario == Scenario.ROLLBACK_ABSENT) {
            builder.environment().remove(ENV_VK_DRIVER_FILES);
            builder.environment().remove(ENV_VK_ICD_FILENAMES);
        } else {
            builder.environment().put(ENV_VK_DRIVER_FILES, ORIGINAL.drivers());
            builder.environment().put(ENV_VK_ICD_FILENAMES, ORIGINAL.icds());
        }
        Process child = builder.start();
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS), "Bootstrap subprocess timed out");
            String log = Files.readString(output);
            assertEquals(0, child.exitValue(), log);
            if (skipNative) {
                assertFalse(log.contains("Initializing 'dev/krispmc/core/KrispNativeEnv'"), log);
                assertFalse(Files.exists(root.resolve(".cache/krispmc")));
                assertFalse(Files.exists(root.resolve("krispmc-cache")));
            }
            assertDiagnostic(scenario, log);
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    private static void assertDiagnostic(Scenario scenario, String log) {
        switch (scenario) {
            case MALFORMED -> assertTrue(log.contains("Malformed properties") && log.contains(CONFIG_FILE), log);
            case INVALID_DISABLED -> assertTrue(log.contains("Invalid krispmc.disabled"), log);
            case INVALID_SDK -> assertTrue(log.contains("Invalid krispmc.sdk"), log);
            case UNREADABLE, DIRECTORY_AS_CONFIG -> assertTrue(log.contains("cannot use configuration"), log);
            case JVM_DISABLED_MALFORMED, UNSUPPORTED_MALFORMED -> assertFalse(log.contains("Malformed properties"), log);
            case NATIVE_DENIED -> {
                assertTrue(log.contains("cannot access the native Vulkan environment"), log);
                assertTrue(log.contains("IllegalCallerException") && log.contains("NoClassDefFoundError"), log);
                assertFalse(log.contains("previous Vulkan overrides restored"), log);
            }
            case LWJGL_SNAPSHOT_FAILED -> assertTrue(log.contains("injected LWJGL snapshot failure"), log);
            case UNREADABLE_SDK_LOADER -> assertTrue(log.contains("unreadable SDK Vulkan loader"), log);
            case UNREADABLE_SDK_ICD -> assertTrue(log.contains("unreadable SDK KosmicKrisp ICD"), log);
            case ROLLBACK_RETRY, ROLLBACK_ABSENT, PROPERTY_MUTATES_THEN_THROWS ->
                    assertTrue(log.contains(APPLY_FAILURE) && log.contains("previous Vulkan overrides restored"), log);
            case ROLLBACK_INCOMPLETE, ROLLBACK_UNEXPECTED_ERROR -> {
                assertTrue(log.contains(APPLY_FAILURE) && log.contains(RESTORE_FAILURE), log);
                assertTrue(log.contains("incomplete override restoration") && log.contains("will not retry"), log);
                assertFalse(log.contains("previous Vulkan overrides restored"), log);
            }
            default -> { }
        }
    }

    public static void main(String[] args) throws Exception {
        Scenario scenario = Scenario.valueOf(args[0]);
        Path root = Path.of(args[1]);
        Path directory = root.resolve("config");
        Overrides sdk = Overrides.forLoader(root.resolve("sdk/lib").resolve(KrispExtractor.LIB_VULKAN),
                root.resolve("sdk/share/vulkan/icd.d").resolve(KrispExtractor.ICD_JSON));

        Overrides original = scenario == Scenario.ROLLBACK_ABSENT ? ABSENT : ORIGINAL;
        if (original.property() != null) {
            System.setProperty(LWJGL_VULKAN_LIBNAME_PROP, original.property());
        } else {
            System.clearProperty(LWJGL_VULKAN_LIBNAME_PROP);
        }
        Configuration.VULKAN_LIBRARY_NAME.set(original.lwjgl());

        switch (scenario) {
            case MISSING_CONFIG -> {
                assertTrue(KrispBootstrap.init(directory));
                Path loader = Path.of(System.getProperty(LWJGL_VULKAN_LIBNAME_PROP));
                assertTrue(loader.startsWith(root.resolve(".cache/krispmc")));
                assertTrue(Files.isRegularFile(loader));
                assertActive(Overrides.forLoader(loader, loader.resolveSibling(KrispExtractor.ICD_JSON)));
            }
            case VALID_CONFIG, JVM_PRECEDENCE, NATIVE_DEFAULT -> {
                assertTrue(KrispBootstrap.init(directory));
                assertActive(sdk);
            }
            case NATIVE_DENIED -> {
                for (int i = 0; i < 2; i++) {
                    assertFalse(KrispBootstrap.init(directory));
                    assertInactive(original);
                }
            }
            case LWJGL_SNAPSHOT_FAILED -> {
                Configuration.VULKAN_LIBRARY_NAME.beforeNextGet(() -> fail("injected LWJGL snapshot failure"));
                assertNoWrites(directory, original);
            }
            case MISSING_SDK, UNREADABLE_SDK_LOADER, UNREADABLE_SDK_ICD -> assertNoWrites(directory, original);
            case PROPERTY_MUTATES_THEN_THROWS -> {
                injectPropertyFailure(scenario);
                assertFalse(KrispBootstrap.init(directory));
                assertInactive(original);
            }
            case ROLLBACK_RETRY, ROLLBACK_ABSENT -> {
                Configuration.VULKAN_LIBRARY_NAME.afterNextSet(() -> {
                    assertFalse(KrispBootstrap.isActive());
                    assertFalse(KrispBootstrap.init(directory), "Do not enter a nested bootstrap");
                    assertEquals(sdk, Overrides.capture());
                    fail(APPLY_FAILURE);
                });
                assertFalse(KrispBootstrap.init(directory));
                assertInactive(original);
                assertTrue(KrispBootstrap.init(directory));
                assertActive(sdk);
            }
            case ROLLBACK_INCOMPLETE, ROLLBACK_UNEXPECTED_ERROR -> {
                injectPropertyFailure(scenario);
                Configuration.VULKAN_LIBRARY_NAME.afterNextSet(() -> fail(APPLY_FAILURE));
                if (scenario == Scenario.ROLLBACK_UNEXPECTED_ERROR) {
                    AssertionError failure = assertThrows(AssertionError.class, () -> KrispBootstrap.init(directory));
                    assertEquals(RESTORE_FAILURE, failure.getMessage());
                } else {
                    assertFalse(KrispBootstrap.init(directory));
                }
                Overrides partial = new Overrides(original.drivers(), original.icds(), sdk.property(), original.lwjgl());
                assertInactive(partial);
                assertFalse(KrispBootstrap.init(directory));
                assertInactive(partial);
            }
            case REPEATED_SUCCESS -> {
                assertTrue(KrispBootstrap.init(directory));
                assertActive(sdk);
                Overrides updated = new Overrides("updated-drivers", "updated-icds", "updated-property", "updated-lwjgl");
                updated.apply();
                assertTrue(KrispBootstrap.init(directory));
                assertActive(updated);

                Files.writeString(directory.resolve(CONFIG_FILE), MALFORMED);
                System.setProperty("krispmc.disabled", "true");
                System.setProperty("krispmc.sdk.path", "/missing");
                System.setProperty("os.version", "25.0");
                assertTrue(KrispBootstrap.init(directory));
                assertTrue(KrispBootstrap.init(null));
                assertActive(updated);
            }
            default -> {
                assertFalse(KrispBootstrap.init(directory));
                assertInactive(original);
            }
        }
    }

    private static void assertNoWrites(Path directory, Overrides original) {
        AtomicBoolean wroteLwjgl = new AtomicBoolean();
        Configuration.VULKAN_LIBRARY_NAME.afterNextSet(() -> wroteLwjgl.set(true));
        assertFalse(KrispBootstrap.init(directory));
        assertFalse(wroteLwjgl.get(), "Must not mutate LWJGL when preflight fails");
        assertInactive(original);
    }

    private static void injectPropertyFailure(Scenario scenario) {
        Properties properties = new Properties() {
            private boolean applied;

            @Override
            public synchronized Object put(Object key, Object value) {
                if (!LWJGL_VULKAN_LIBNAME_PROP.equals(key)) {
                    return super.put(key, value);
                }
                if (ORIGINAL.property().equals(value)) {
                    switch (scenario) {
                        case ROLLBACK_INCOMPLETE -> throw new SecurityException(RESTORE_FAILURE);
                        case ROLLBACK_UNEXPECTED_ERROR -> throw new AssertionError(RESTORE_FAILURE);
                        default -> { }
                    }
                }
                Object previous = super.put(key, value);
                if (scenario == Scenario.PROPERTY_MUTATES_THEN_THROWS && !applied) {
                    applied = true;
                    throw new SecurityException(APPLY_FAILURE);
                }
                return previous;
            }
        };
        properties.putAll(System.getProperties());
        System.setProperties(properties);
    }

    private static void fail(String message) {
        throw new IllegalStateException(message);
    }

    private static void assertActive(Overrides expected) {
        assertTrue(KrispBootstrap.isActive());
        assertEquals(expected, Overrides.capture());
    }

    private static void assertInactive(Overrides expected) {
        assertFalse(KrispBootstrap.isActive());
        assertEquals(expected, Overrides.capture());
    }

    private static Path createSdk(Path root) throws IOException {
        Files.writeString(Files.createDirectories(root.resolve("lib"))
                .resolve(KrispExtractor.LIB_VULKAN), "fixture; never loaded");
        Files.writeString(Files.createDirectories(root.resolve("share/vulkan/icd.d"))
                .resolve(KrispExtractor.ICD_JSON), "{}");
        return root;
    }

    private static void makeUnreadable(Path file) throws IOException {
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
        assumeFalse(Files.isReadable(file), "Fixture must be unreadable by the current user");
    }

    private record Overrides(String drivers, String icds, String property, String lwjgl) {
        static Overrides forLoader(Path loader, Path icd) {
            return new Overrides(icd.toString(), icd.toString(), loader.toString(), loader.toString());
        }

        static Overrides capture() {
            return new Overrides(inheritedEnv(ENV_VK_DRIVER_FILES), inheritedEnv(ENV_VK_ICD_FILENAMES),
                    System.getProperty(LWJGL_VULKAN_LIBNAME_PROP), Configuration.VULKAN_LIBRARY_NAME.get());
        }

        // No ProcessBuilder.environment() call: a native child inherits the live environment,
        // unlike Java's System.getenv() cache, and this observer needs no FFM access.
        private static String inheritedEnv(String name) {
            try {
                Process probe = new ProcessBuilder("/usr/bin/printenv", name).start();
                String result = new String(probe.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                int status = probe.waitFor();
                if (status == 1) {
                    return null;
                }
                assertEquals(0, status);
                return result.substring(0, result.length() - 1);
            } catch (IOException | InterruptedException failure) {
                throw new AssertionError("Could not inspect inherited " + name, failure);
            }
        }

        void apply() {
            KrispNativeEnv.setenv(ENV_VK_DRIVER_FILES, drivers);
            KrispNativeEnv.setenv(ENV_VK_ICD_FILENAMES, icds);
            System.setProperty(LWJGL_VULKAN_LIBNAME_PROP, property);
            Configuration.VULKAN_LIBRARY_NAME.set(lwjgl);
        }
    }
}
