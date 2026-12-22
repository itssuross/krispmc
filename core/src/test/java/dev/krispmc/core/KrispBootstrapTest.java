package dev.krispmc.core;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.lwjgl.system.Configuration;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import static dev.krispmc.core.KrispBootstrap.ENV_VK_DRIVER_FILES;
import static dev.krispmc.core.KrispBootstrap.ENV_VK_ICD_FILENAMES;
import static dev.krispmc.core.KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Mutates process-wide Vulkan overrides and bootstrap state")
class KrispBootstrapTest {
    private static final Overrides ORIGINAL_OVERRIDES =
            new Overrides("/existing/driver.json", null, "/existing/libvulkan.dylib", "MoltenVK");

    private final Field activeField = activeField();
    private Overrides previousOverrides;
    private boolean previouslyActive;

    @BeforeEach
    void isolateBootstrapState() throws IllegalAccessException {
        previousOverrides = Overrides.capture();
        previouslyActive = activeField.getBoolean(null);
        activeField.setBoolean(null, false);
        ORIGINAL_OVERRIDES.apply();
    }

    @AfterEach
    void restoreBootstrapState() throws IllegalAccessException {
        Configuration.VULKAN_LIBRARY_NAME.afterNextSet(null);
        try {
            previousOverrides.apply();
        } finally {
            activeField.setBoolean(null, previouslyActive);
        }
    }

    @Test
    void returnsInactiveWhenDisabled() {
        KrispConfig disabled = new KrispConfig(true, false, "");
        assertFalse(KrispBootstrap.init(disabled, true));
        assertFalse(KrispBootstrap.isActive());
        assertEquals(ORIGINAL_OVERRIDES, Overrides.capture());
    }

    @Test
    void returnsInactiveOnUnsupportedHost() {
        KrispConfig enabled = new KrispConfig(false, false, "");
        assertFalse(KrispBootstrap.init(enabled, false));
        assertFalse(KrispBootstrap.isActive());
        assertEquals(ORIGINAL_OVERRIDES, Overrides.capture());
    }

    @Test
    void preservesOverridesWhenSdkPathIsMissing(@TempDir Path tempDir) {
        assertFalse(KrispBootstrap.init(sdkConfig(tempDir.resolve("missing")), true));
        assertFalse(KrispBootstrap.isActive());
        assertEquals(ORIGINAL_OVERRIDES, Overrides.capture());
    }

    @Test
    void configReadsFileAndSystemPropertyOverrides(@TempDir Path tempDir) throws IOException {
        Path propsFile = tempDir.resolve("krispmc.properties");
        Files.writeString(propsFile, "disabled=false\nsdk=true\nsdk.path=/from/file\n");

        Properties sysProps = new Properties();
        sysProps.setProperty(KrispConfig.PROP_DISABLED, "true");

        KrispConfig loaded = KrispConfig.load(propsFile, sysProps);
        assertTrue(loaded.disabled());
        assertTrue(loaded.useSdk());
        assertEquals("/from/file", loaded.sdkPath());
    }

    @Test
    void repeatedIdenticalInitDoesNotRewriteOverrides(@TempDir Path tempDir) throws IOException {
        Overrides expected = createSdk(tempDir);
        KrispConfig config = sdkConfig(tempDir);
        assertTrue(KrispBootstrap.init(config, true));
        assertEquals(expected, Overrides.capture());

        // Changes made after activation must not be overwritten by another init.
        Overrides updated = new Overrides("updated-driver", "updated-icd", "updated-property", "updated-lwjgl");
        updated.apply();

        assertActiveWithOverrides(KrispBootstrap.init(config, true), updated);
    }

    @Test
    void activeBootstrapIgnoresInvalidSdk(@TempDir Path tempDir) throws IOException {
        Overrides expected = createSdk(tempDir);
        assertTrue(KrispBootstrap.init(sdkConfig(tempDir), true));

        KrispConfig missingSdk = sdkConfig(tempDir.resolve("missing"));
        assertActiveWithOverrides(
                KrispBootstrap.init(missingSdk, true, getClass().getClassLoader()), expected);
    }

    @Test
    void activeBootstrapIgnoresDisabledConfiguration(@TempDir Path tempDir) throws IOException {
        Overrides expected = createSdk(tempDir);
        assertTrue(KrispBootstrap.init(sdkConfig(tempDir), true));

        assertActiveWithOverrides(KrispBootstrap.init(new KrispConfig(true, false, ""), true), expected);
    }

    @Test
    void activeBootstrapIgnoresUnsupportedHost(@TempDir Path tempDir) throws IOException {
        Overrides expected = createSdk(tempDir);
        KrispConfig config = sdkConfig(tempDir);
        assertTrue(KrispBootstrap.init(config, true));

        assertActiveWithOverrides(KrispBootstrap.init(config, false), expected);
    }

    @Test
    void activeBootstrapIgnoresDisabledPublicInit(@TempDir Path tempDir) throws IOException {
        Overrides expected = createSdk(tempDir);
        assertTrue(KrispBootstrap.init(sdkConfig(tempDir), true));

        String previousDisabled = System.getProperty(KrispConfig.PROP_DISABLED);
        try {
            System.setProperty(KrispConfig.PROP_DISABLED, "true");
            assertActiveWithOverrides(KrispBootstrap.init(), expected);
        } finally {
            restoreProperty(KrispConfig.PROP_DISABLED, previousDisabled);
        }
    }

    @Test
    void rollsBackPartialInitializationAndAllowsRetry(@TempDir Path tempDir) throws IOException {
        Overrides expected = createSdk(tempDir);
        KrispConfig config = sdkConfig(tempDir);
        AtomicReference<Overrides> overridesAtFailure = new AtomicReference<>();
        Configuration.VULKAN_LIBRARY_NAME.afterNextSet(() -> {
            overridesAtFailure.set(Overrides.capture());
            throw new IllegalStateException("Injected LWJGL configuration failure");
        });

        assertFalse(KrispBootstrap.init(config, true));
        assertFalse(KrispBootstrap.isActive());
        assertEquals(expected, overridesAtFailure.get());
        assertEquals(ORIGINAL_OVERRIDES, Overrides.capture());

        assertActiveWithOverrides(KrispBootstrap.init(config, true), expected);
    }

    private static void assertActiveWithOverrides(boolean initialized, Overrides expected) {
        assertTrue(initialized);
        assertTrue(KrispBootstrap.isActive());
        assertEquals(expected, Overrides.capture());
    }

    private static KrispConfig sdkConfig(Path sdkDir) {
        return new KrispConfig(false, true, sdkDir.toString());
    }

    private static Overrides createSdk(Path sdkDir) throws IOException {
        Path libDir = Files.createDirectories(sdkDir.resolve("lib"));
        Path icdDir = Files.createDirectories(sdkDir.resolve("share/vulkan/icd.d"));
        String lib = Files.writeString(libDir.resolve(KrispExtractor.LIB_VULKAN), "stub").toString();
        String icd = Files.writeString(icdDir.resolve(KrispExtractor.ICD_JSON), "{}").toString();
        return new Overrides(icd, icd, lib, lib);
    }

    private static Field activeField() {
        try {
            Field field = KrispBootstrap.class.getDeclaredField("active");
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            throw new AssertionError("Could not isolate bootstrap state", e);
        }
    }

    private static void restoreProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }

    private record Overrides(String driverFiles, String icdFilenames, String libName, String lwjglLibName) {
        static Overrides capture() {
            return new Overrides(
                    KrispNativeEnv.getenv(ENV_VK_DRIVER_FILES),
                    KrispNativeEnv.getenv(ENV_VK_ICD_FILENAMES),
                    System.getProperty(LWJGL_VULKAN_LIBNAME_PROP),
                    Configuration.VULKAN_LIBRARY_NAME.get());
        }

        void apply() {
            restoreEnv(ENV_VK_DRIVER_FILES, driverFiles);
            restoreEnv(ENV_VK_ICD_FILENAMES, icdFilenames);
            restoreProperty(LWJGL_VULKAN_LIBNAME_PROP, libName);
            Configuration.VULKAN_LIBRARY_NAME.set(lwjglLibName);
        }

        private static void restoreEnv(String name, String value) {
            if (value == null) {
                KrispNativeEnv.unsetenv(name);
            } else {
                KrispNativeEnv.setenv(name, value);
            }
        }
    }
}
