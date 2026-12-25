package dev.krispmc.core;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Sets up KosmicKrisp before Minecraft or LWJGL binds a Vulkan provider.
 * This does not select a Minecraft renderer or load a Vulkan library.
 */
public final class KrispBootstrap {
    public static final String LWJGL_VULKAN_LIBNAME_PROP = "org.lwjgl.vulkan.libname";
    public static final String ENV_VK_DRIVER_FILES = "VK_DRIVER_FILES";
    public static final String ENV_VK_ICD_FILENAMES = "VK_ICD_FILENAMES";
    private static final String LWJGL_CONFIG_CLASS = "org.lwjgl.system.Configuration";

    private enum State { INACTIVE, INITIALIZING, ACTIVE, RESTORATION_FAILED }

    private static final System.Logger LOGGER = System.getLogger("KrispMC");
    private static volatile State state = State.INACTIVE;

    private KrispBootstrap() {
    }

    public static synchronized boolean init(Path configDirectory) {
        switch (state) {
            case ACTIVE -> { return true; }
            case RESTORATION_FAILED -> {
                LOGGER.log(System.Logger.Level.WARNING,
                        "KrispMC will not retry after incomplete override restoration; restart the JVM.");
                return false;
            }
            case INITIALIZING -> { return false; }
            case INACTIVE -> state = State.INITIALIZING;
        }
        try {
            return initialize(configDirectory);
        } finally {
            if (state == State.INITIALIZING) {
                state = State.INACTIVE;
            }
        }
    }

    private static boolean initialize(Path configDirectory) {
        if (!KrispPlatform.isSupportedHost()) {
            LOGGER.log(System.Logger.Level.INFO,
                    "KrispMC inactive: host does not meet macOS 26+ arm64 floor.");
            return false;
        }
        if (Boolean.parseBoolean(System.getProperty(KrispConfig.PROP_DISABLED, "").trim())) {
            return disabled();
        }
        if (configDirectory == null || !configDirectory.isAbsolute()) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "KrispMC inactive: loader did not provide an absolute instance config directory.");
            return false;
        }

        Path configPath = configDirectory.resolve("krispmc.properties");
        KrispConfig config;
        try {
            config = KrispConfig.load(configPath, System.getProperties());
        } catch (IOException | SecurityException failure) {
            return unchanged("cannot use configuration " + configPath + ": " + failure.getMessage(), failure);
        }
        if (config.disabled()) {
            return disabled();
        }

        String previousDrivers;
        String previousIcds;
        try {
            previousDrivers = KrispNativeEnv.snapshot(ENV_VK_DRIVER_FILES);
            previousIcds = KrispNativeEnv.snapshot(ENV_VK_ICD_FILENAMES);
        } catch (IllegalCallerException | LinkageError failure) {
            // A denied downcall can poison the binding class; subsequent access then throws NoClassDefFoundError.
            Module module = KrispBootstrap.class.getModule();
            return unchanged("cannot access the native Vulkan environment ("
                    + (module.isNamed() ? "module " + module.getName() : "unnamed module")
                    + "); check Java native access and libc availability", failure);
        }

        String previousProperty;
        LwjglConfigHandle lwjgl;
        Object previousLwjgl;
        try {
            Object property = System.getProperties().get(LWJGL_VULKAN_LIBNAME_PROP);
            if (property != null && !(property instanceof String)) {
                return unchanged("cannot snapshot non-string system property " + LWJGL_VULKAN_LIBNAME_PROP,
                        null);
            }
            previousProperty = (String) property;
            lwjgl = resolveLwjglConfig();
            previousLwjgl = lwjgl.get();
        } catch (ReflectiveOperationException | SecurityException | LinkageError failure) {
            return unchanged("cannot snapshot the LWJGL Vulkan overrides", failure);
        }

        ResolvedNatives natives;
        try {
            natives = resolveNatives(config);
        } catch (IOException | InvalidPathException | SecurityException failure) {
            return unchanged("cannot prepare the KosmicKrisp native resources: " + failure.getMessage(), failure);
        }
        String icdPath = natives.icdJsonPath().toAbsolutePath().toString();
        String libVulkanPath = natives.libVulkanPath().toAbsolutePath().toString();
        return applyOverrides(icdPath, libVulkanPath, lwjgl, previousDrivers, previousIcds, previousProperty, previousLwjgl);
    }

    private static boolean applyOverrides(
            String icdPath, String loaderPath, LwjglConfigHandle lwjgl,
            String previousDrivers, String previousIcds, String previousProperty, Object previousLwjgl
    ) {
        boolean icdsAttempted = false;
        boolean propertyAttempted = false;
        boolean lwjglAttempted = false;
        try {
            KrispNativeEnv.setenv(ENV_VK_DRIVER_FILES, icdPath);
            icdsAttempted = true;
            KrispNativeEnv.setenv(ENV_VK_ICD_FILENAMES, icdPath);
            propertyAttempted = true;
            System.setProperty(LWJGL_VULKAN_LIBNAME_PROP, loaderPath);
            lwjglAttempted = true;
            lwjgl.set(loaderPath);
        } catch (ReflectiveOperationException | RuntimeException | Error failure) {
            state = State.RESTORATION_FAILED;
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            LOGGER.log(System.Logger.Level.WARNING, "KrispMC could not apply the Vulkan overrides.", failure);
            Rollback rollback = new Rollback();
            rollback.restore(ENV_VK_DRIVER_FILES,
                    () -> KrispNativeEnv.restore(ENV_VK_DRIVER_FILES, previousDrivers));
            if (icdsAttempted) {
                rollback.restore(ENV_VK_ICD_FILENAMES,
                        () -> KrispNativeEnv.restore(ENV_VK_ICD_FILENAMES, previousIcds));
            }
            // Configuration caches the property at class initialization; restore the property first,
            // then restore the cached value independently (they may originally have differed).
            if (propertyAttempted) {
                rollback.restore(LWJGL_VULKAN_LIBNAME_PROP, () -> restoreProperty(previousProperty));
            }
            if (lwjglAttempted) {
                rollback.restore("LWJGL Configuration.VULKAN_LIBRARY_NAME", () -> lwjgl.set(previousLwjgl));
            }

            if (rollback.complete) {
                LOGGER.log(System.Logger.Level.WARNING, "KrispMC inactive: previous Vulkan overrides restored.");
                state = State.INITIALIZING;
            } else {
                LOGGER.log(System.Logger.Level.ERROR,
                        "KrispMC inactive with incomplete override restoration; Vulkan overrides may still be changed. Restart the JVM.");
            }
            if (failure instanceof Error error && !(error instanceof LinkageError)) {
                if (rollback.unexpectedError != null && rollback.unexpectedError != error) {
                    error.addSuppressed(rollback.unexpectedError);
                }
                throw error;
            }
            if (rollback.unexpectedError != null) {
                throw rollback.unexpectedError;
            }
            if (failure instanceof RuntimeException unexpected
                    && !(unexpected instanceof SecurityException
                    || unexpected instanceof IllegalCallerException
                    || unexpected instanceof KrispNativeEnv.NativeEnvironmentException)) {
                throw unexpected;
            }
            return false;
        }

        state = State.ACTIVE;
        LOGGER.log(System.Logger.Level.INFO,
                "KrispMC setup complete (pre-binding): loader={0}, icd={1}", loaderPath, icdPath);
        return true;
    }

    private static boolean disabled() {
        LOGGER.log(System.Logger.Level.INFO, "KrispMC disabled via configuration.");
        return false;
    }

    private static boolean unchanged(String reason, Throwable failure) {
        LOGGER.log(System.Logger.Level.WARNING,
                "KrispMC inactive: " + reason + "; no Vulkan overrides applied.", failure);
        return false;
    }

    public static boolean isActive() {
        return state == State.ACTIVE;
    }

    private record ResolvedNatives(Path libVulkanPath, Path icdJsonPath) {
    }

    private record LwjglConfigHandle(Object instance, Method getter, Method setter) {
        Object get() throws ReflectiveOperationException {
            return invoke(getter);
        }

        void set(Object value) throws ReflectiveOperationException {
            invoke(setter, value);
        }

        private Object invoke(Method method, Object... args) throws ReflectiveOperationException {
            try {
                return method.invoke(instance, args);
            } catch (InvocationTargetException failure) {
                // Do not turn fatal JVM errors (or other unexpected Errors) into reflective failures.
                if (failure.getCause() instanceof Error error) {
                    throw error;
                }
                throw failure;
            }
        }
    }

    private static LwjglConfigHandle resolveLwjglConfig() throws ReflectiveOperationException {
        ClassLoader ownLoader = KrispBootstrap.class.getClassLoader();
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        Class<?> configClass;
        try {
            configClass = Class.forName(LWJGL_CONFIG_CLASS, true, contextLoader != null ? contextLoader : ownLoader);
        } catch (ClassNotFoundException notInContextLoader) {
            if (contextLoader == null || contextLoader == ownLoader) {
                throw notInContextLoader;
            }
            configClass = Class.forName(LWJGL_CONFIG_CLASS, true, ownLoader);
        }
        Object instance = configClass.getField("VULKAN_LIBRARY_NAME").get(null);
        if (!configClass.isInstance(instance)) {
            throw new ReflectiveOperationException("LWJGL Configuration.VULKAN_LIBRARY_NAME is unavailable");
        }
        return new LwjglConfigHandle(instance, configClass.getMethod("get"), configClass.getMethod("set", Object.class));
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
            if (!Files.isRegularFile(libVulkan) || !Files.isReadable(libVulkan)) {
                throw new IOException("Missing or unreadable SDK Vulkan loader: " + libVulkan);
            }
            if (!Files.isRegularFile(icdJson) || !Files.isReadable(icdJson)) {
                throw new IOException("Missing or unreadable SDK KosmicKrisp ICD: " + icdJson);
            }
            return new ResolvedNatives(libVulkan, icdJson);
        }

        KrispExtractor.ExtractedNatives extracted = KrispExtractor.extract();
        return new ResolvedNatives(extracted.libVulkanPath(), extracted.icdJsonPath());
    }

    private static void restoreProperty(String previousProperty) {
        if (previousProperty == null) {
            System.clearProperty(LWJGL_VULKAN_LIBNAME_PROP);
        } else {
            System.setProperty(LWJGL_VULKAN_LIBNAME_PROP, previousProperty);
        }
    }

    @FunctionalInterface
    private interface Restoration {
        void run() throws ReflectiveOperationException;
    }

    private static final class Rollback {
        private boolean complete = true;
        private Error unexpectedError;

        void restore(String override, Restoration restoration) {
            try {
                restoration.run();
            } catch (ReflectiveOperationException | RuntimeException | Error failure) {
                if (failure instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                complete = false;
                LOGGER.log(System.Logger.Level.ERROR, "KrispMC could not restore " + override + ".", failure);
                if (failure instanceof Error error && !(error instanceof LinkageError)) {
                    if (unexpectedError == null) {
                        unexpectedError = error;
                    } else if (unexpectedError != error) {
                        unexpectedError.addSuppressed(error);
                    }
                }
            }
        }
    }
}
