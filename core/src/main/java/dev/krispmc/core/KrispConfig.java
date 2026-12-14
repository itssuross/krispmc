package dev.krispmc.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Runtime configuration for KrispMC resolved from JVM system properties and
 * an optional {@code config/krispmc.properties} file.
 */
public record KrispConfig(boolean disabled, boolean useSdk, String sdkPath) {

    public static final String PROP_DISABLED = "krispmc.disabled";
    public static final String PROP_SDK = "krispmc.sdk";
    public static final String PROP_SDK_PATH = "krispmc.sdk.path";
    public static final Path DEFAULT_CONFIG_PATH = Path.of("config", "krispmc.properties");

    public static KrispConfig load() {
        return load(DEFAULT_CONFIG_PATH, System.getProperties());
    }

    public static KrispConfig load(Path configPath, Properties systemProperties) {
        Properties fileProps = new Properties();
        if (configPath != null && Files.isRegularFile(configPath)) {
            try (InputStream in = Files.newInputStream(configPath)) {
                fileProps.load(in);
            } catch (IOException ignored) {
                // Fall back to system properties if config file cannot be read.
            }
        }

        boolean disabled = parseBoolean(resolve(systemProperties, fileProps, PROP_DISABLED, "disabled"));
        String sdkPath = resolve(systemProperties, fileProps, PROP_SDK_PATH, "sdk.path");
        boolean useSdk = parseBoolean(resolve(systemProperties, fileProps, PROP_SDK, "sdk"))
                || (sdkPath != null && !sdkPath.isBlank());

        return new KrispConfig(disabled, useSdk, sdkPath != null ? sdkPath.trim() : "");
    }

    private static String resolve(Properties sysProps, Properties fileProps, String sysKey, String fileKey) {
        String sysVal = sysProps.getProperty(sysKey);
        if (sysVal != null) {
            return sysVal;
        }
        String fileVal = fileProps.getProperty(sysKey);
        return fileVal != null ? fileVal : fileProps.getProperty(fileKey);
    }

    private static boolean parseBoolean(String value) {
        return value != null && Boolean.parseBoolean(value.trim());
    }
}
