package dev.krispmc.core;

/**
 * Identifies whether the current host meets KrispMC's runtime floor
 * (macOS 26+ on Apple Silicon {@code arm64}).
 */
public final class KrispPlatform {
    private static final int MIN_MACOS_MAJOR = 26;

    private KrispPlatform() {
    }

    public static boolean isSupportedHost() {
        return isSupportedHost(
                System.getProperty("os.name", ""),
                System.getProperty("os.arch", ""),
                System.getProperty("os.version", "")
        );
    }

    public static boolean isSupportedHost(String osName, String osArch, String osVersion) {
        if (!osName.toLowerCase(java.util.Locale.ROOT).contains("mac")) {
            return false;
        }
        if (!"aarch64".equals(osArch) && !"arm64".equals(osArch)) {
            return false;
        }
        return parseMajorVersion(osVersion) >= MIN_MACOS_MAJOR;
    }

    static int parseMajorVersion(String version) {
        if (version == null || version.isEmpty()) {
            return -1;
        }
        int dot = version.indexOf('.');
        String majorPart = dot >= 0 ? version.substring(0, dot) : version;
        try {
            return Integer.parseInt(majorPart.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
