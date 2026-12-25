package dev.krispmc.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Properties;

/**
 * Runtime configuration for KrispMC resolved from JVM system properties and
 * an optional {@code config/krispmc.properties} file.
 */
public record KrispConfig(boolean disabled, boolean useSdk, String sdkPath) {

    public static final String PROP_DISABLED = "krispmc.disabled";
    public static final String PROP_SDK = "krispmc.sdk";
    public static final String PROP_SDK_PATH = "krispmc.sdk.path";

    public static KrispConfig load(Path configPath, Properties systemProperties) throws IOException {
        Properties fileProps = new Properties();
        if (configPath != null && configExists(configPath)) {
            try (InputStream in = Files.newInputStream(configPath)) {
                fileProps.load(in);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Malformed properties (check Unicode escapes)", malformed);
            }
        }

        boolean disabled = parseBoolean(resolve(systemProperties, fileProps, PROP_DISABLED, "disabled"), PROP_DISABLED);
        String sdkPath = resolve(systemProperties, fileProps, PROP_SDK_PATH, "sdk.path");
        boolean useSdk = parseBoolean(resolve(systemProperties, fileProps, PROP_SDK, "sdk"), PROP_SDK)
                || (sdkPath != null && !sdkPath.isBlank());

        return new KrispConfig(disabled, useSdk, sdkPath != null ? sdkPath.trim() : "");
    }

    private static boolean configExists(Path path) throws IOException {
        try {
            if (!Files.readAttributes(path, BasicFileAttributes.class).isRegularFile()) {
                throw new IOException("Expected a regular configuration file");
            }
            return true;
        } catch (NoSuchFileException missing) {
            if (Files.isSymbolicLink(path)) {
                throw missing;
            }
            return false;
        }
    }

    private static String resolve(Properties sysProps, Properties fileProps, String sysKey, String fileKey) {
        String sysVal = sysProps.getProperty(sysKey);
        if (sysVal != null) {
            return sysVal;
        }
        String fileVal = fileProps.getProperty(sysKey);
        return fileVal != null ? fileVal : fileProps.getProperty(fileKey);
    }

    private static boolean parseBoolean(String value, String setting) throws IOException {
        if (value == null || value.trim().equalsIgnoreCase("false")) {
            return false;
        }
        if (value.trim().equalsIgnoreCase("true")) {
            return true;
        }
        throw new IOException("Invalid " + setting + ": expected true or false");
    }
}
