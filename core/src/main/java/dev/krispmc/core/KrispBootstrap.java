package dev.krispmc.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Bootstraps KosmicKrisp + Khronos Vulkan Loader before {@code VK.create()} runs.
 * Falls back cleanly to vanilla MoltenVK on unsupported hosts, disable flags, or errors.
 */
public final class KrispBootstrap {
    public static final String LWJGL_VULKAN_LIBNAME_PROP = "org.lwjgl.vulkan.libname";
    public static final String ENV_VK_DRIVER_FILES = "VK_DRIVER_FILES";
    public static final String ENV_VK_ICD_FILENAMES = "VK_ICD_FILENAMES";

    private static final System.Logger LOGGER = System.getLogger("KrispMC");
    private static volatile boolean active;

    private KrispBootstrap() {
    }

    public static synchronized boolean init() {
        return init(KrispConfig.load(), KrispPlatform.isSupportedHost());
    }

    static synchronized boolean init(KrispConfig config, boolean supportedHost) {
        if (!supportedHost) {
            LOGGER.log(System.Logger.Level.INFO,
                    "KrispMC inactive: host does not meet macOS 26+ arm64 floor.");
            active = false;
            return false;
        }
        if (config.disabled()) {
            LOGGER.log(System.Logger.Level.INFO,
                    "KrispMC disabled via configuration; using vanilla MoltenVK.");
            active = false;
            return false;
        }

        String prevDriverFiles = KrispNativeEnv.getenv(ENV_VK_DRIVER_FILES);
        String prevIcdFilenames = KrispNativeEnv.getenv(ENV_VK_ICD_FILENAMES);
        String prevLibName = System.getProperty(LWJGL_VULKAN_LIBNAME_PROP);

        try {
            ResolvedNatives natives = resolveNatives(config);
            String icdPath = natives.icdJsonPath().toAbsolutePath().toString();
            String libVulkanPath = natives.libVulkanPath().toAbsolutePath().toString();

            KrispNativeEnv.setenv(ENV_VK_DRIVER_FILES, icdPath);
            KrispNativeEnv.setenv(ENV_VK_ICD_FILENAMES, icdPath);
            System.setProperty(LWJGL_VULKAN_LIBNAME_PROP, libVulkanPath);

            active = true;
            LOGGER.log(System.Logger.Level.INFO,
                    "KrispMC active: loader={0}, icd={1}", libVulkanPath, icdPath);
            return true;
        } catch (Throwable t) {
            restoreOverrides(prevDriverFiles, prevIcdFilenames, prevLibName);
            active = false;
            LOGGER.log(System.Logger.Level.WARNING,
                    "KrispMC failed to initialize KosmicKrisp; falling back to vanilla MoltenVK: {0}",
                    t.getMessage());
            return false;
        }
    }

    public static boolean isActive() {
        return active;
    }

    private record ResolvedNatives(Path libVulkanPath, Path icdJsonPath) {
    }

    private static ResolvedNatives resolveNatives(KrispConfig config) throws IOException {
        if (config.useSdk()) {
            String sdkRoot = !config.sdkPath().isBlank()
                    ? config.sdkPath()
                    : System.getenv("VULKAN_SDK");
            if (sdkRoot == null || sdkRoot.isBlank()) {
                throw new IOException("SDK mode requested but krispmc.sdk.path and VULKAN_SDK are unset");
            }
            Path sdkDir = Path.of(sdkRoot);
            Path libVulkan = sdkDir.resolve("lib").resolve(KrispExtractor.LIB_VULKAN);
            Path icdJson = sdkDir.resolve("share").resolve("vulkan").resolve("icd.d").resolve(KrispExtractor.ICD_JSON);
            if (!Files.isRegularFile(libVulkan)) {
                throw new IOException("Missing SDK Vulkan loader: " + libVulkan);
            }
            if (!Files.isRegularFile(icdJson)) {
                throw new IOException("Missing SDK KosmicKrisp ICD: " + icdJson);
            }
            return new ResolvedNatives(libVulkan, icdJson);
        }

        KrispExtractor.ExtractedNatives extracted = KrispExtractor.extract();
        return new ResolvedNatives(extracted.libVulkanPath(), extracted.icdJsonPath());
    }

    private static void restoreOverrides(String prevDriverFiles, String prevIcdFilenames, String prevLibName) {
        try {
            restoreEnv(ENV_VK_DRIVER_FILES, prevDriverFiles);
            restoreEnv(ENV_VK_ICD_FILENAMES, prevIcdFilenames);
        } catch (Throwable ignored) {
            // Best-effort cleanup.
        }
        if (prevLibName != null) {
            System.setProperty(LWJGL_VULKAN_LIBNAME_PROP, prevLibName);
        } else {
            System.clearProperty(LWJGL_VULKAN_LIBNAME_PROP);
        }
    }

    private static void restoreEnv(String name, String prevValue) {
        if (prevValue != null) {
            KrispNativeEnv.setenv(name, prevValue);
        } else {
            KrispNativeEnv.unsetenv(name);
        }
    }
}
