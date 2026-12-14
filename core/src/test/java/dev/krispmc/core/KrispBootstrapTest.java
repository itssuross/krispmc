package dev.krispmc.core;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KrispBootstrapTest {

    @AfterEach
    void cleanupOverrides() {
        KrispNativeEnv.unsetenv(KrispBootstrap.ENV_VK_DRIVER_FILES);
        KrispNativeEnv.unsetenv(KrispBootstrap.ENV_VK_ICD_FILENAMES);
        System.clearProperty(KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP);
    }

    @Test
    void returnsInactiveWhenDisabled() {
        KrispConfig disabled = new KrispConfig(true, false, "");
        assertFalse(KrispBootstrap.init(disabled, true));
        assertFalse(KrispBootstrap.isActive());
        assertNull(KrispNativeEnv.getenv(KrispBootstrap.ENV_VK_DRIVER_FILES));
        assertNull(System.getProperty(KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP));
    }

    @Test
    void returnsInactiveOnUnsupportedHost() {
        KrispConfig enabled = new KrispConfig(false, false, "");
        assertFalse(KrispBootstrap.init(enabled, false));
        assertFalse(KrispBootstrap.isActive());
        assertNull(KrispNativeEnv.getenv(KrispBootstrap.ENV_VK_ICD_FILENAMES));
    }

    @Test
    void cleansUpOverridesWhenSdkPathIsMissing(@TempDir Path tempDir) {
        KrispNativeEnv.setenv(KrispBootstrap.ENV_VK_DRIVER_FILES, "/existing/driver.json");
        System.setProperty(KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP, "/existing/libvulkan.dylib");

        KrispConfig missingSdk = new KrispConfig(false, true, tempDir.resolve("nonexistent").toString());
        assertFalse(KrispBootstrap.init(missingSdk, true));
        assertFalse(KrispBootstrap.isActive());
        assertEquals("/existing/driver.json", KrispNativeEnv.getenv(KrispBootstrap.ENV_VK_DRIVER_FILES));
        assertNull(KrispNativeEnv.getenv(KrispBootstrap.ENV_VK_ICD_FILENAMES));
        assertEquals("/existing/libvulkan.dylib", System.getProperty(KrispBootstrap.LWJGL_VULKAN_LIBNAME_PROP));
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
}
