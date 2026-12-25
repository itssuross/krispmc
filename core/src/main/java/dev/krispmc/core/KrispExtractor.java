package dev.krispmc.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts bundled macOS arm64 Vulkan Loader + KosmicKrisp binaries, verifies SHA-256
 * checksums, and rewrites the ICD manifest's {@code library_path} to the extracted dylib.
 */
public final class KrispExtractor {
    public static final String RESOURCE_PREFIX = "natives/macos-arm64/";
    public static final String LIB_VULKAN = "libvulkan.1.dylib";
    public static final String LIB_KOSMICKRISP = "libvulkan_kosmickrisp.dylib";
    public static final String ICD_JSON = "libkosmickrisp_icd.json";
    public static final String MANIFEST_SHA256 = "manifest.sha256";

    private static final List<String> REQUIRED_FILES = List.of(LIB_VULKAN, LIB_KOSMICKRISP, ICD_JSON);
    private static final Pattern SHA256_PATTERN = Pattern.compile("[0-9a-fA-F]{64}");
    private static final Pattern LIBRARY_PATH_PATTERN =
            Pattern.compile("(\"library_path\"\\s*:\\s*\")([^\"]*)(\")");

    public record ExtractedNatives(Path libVulkanPath, Path kosmicKrispPath, Path icdJsonPath) {
    }

    private KrispExtractor() {
    }

    public static ExtractedNatives extract() throws IOException {
        return extract(defaultCacheRoot(), KrispExtractor.class.getClassLoader());
    }

    public static ExtractedNatives extract(Path cacheRoot, ClassLoader loader) throws IOException {
        byte[] manifestBytes = readResourceBytes(loader, RESOURCE_PREFIX + MANIFEST_SHA256);
        Map<String, String> expectedHashes = parseManifest(manifestBytes);
        String manifestHash = sha256Hex(manifestBytes);
        String prefix = manifestHash.substring(0, 12);

        Path targetDir = resolveWritableCacheDir(cacheRoot, prefix);
        Path libVulkan = extractAndVerify(loader, targetDir, LIB_VULKAN, expectedHashes.get(LIB_VULKAN));
        Path kosmicKrisp = extractAndVerify(loader, targetDir, LIB_KOSMICKRISP, expectedHashes.get(LIB_KOSMICKRISP));

        byte[] icdBytes = readResourceBytes(loader, RESOURCE_PREFIX + ICD_JSON);
        verifyDigest(icdBytes, ICD_JSON, expectedHashes.get(ICD_JSON));

        String rawIcd = new String(icdBytes, StandardCharsets.UTF_8);
        String rewrittenIcd = rewriteLibraryPath(rawIcd, kosmicKrisp.toAbsolutePath().toString());
        Path icdPath = targetDir.resolve(ICD_JSON);
        writeAtomically(icdPath, rewrittenIcd.getBytes(StandardCharsets.UTF_8));

        return new ExtractedNatives(libVulkan, kosmicKrisp, icdPath);
    }

    static String rewriteLibraryPath(String icdJson, String absoluteDylibPath) throws IOException {
        Matcher matcher = LIBRARY_PATH_PATTERN.matcher(icdJson);
        if (!matcher.find()) {
            throw new IOException("ICD JSON does not contain a library_path field");
        }
        String escapedPath = Matcher.quoteReplacement(absoluteDylibPath.replace("\\", "\\\\").replace("\"", "\\\""));
        return matcher.replaceFirst("$1" + escapedPath + "$3");
    }

    static Path defaultCacheRoot() {
        String userHome = System.getProperty("user.home", "");
        if (!userHome.isBlank()) {
            Path homeCache = Path.of(userHome, ".cache", "krispmc");
            try {
                Files.createDirectories(homeCache);
                if (Files.isWritable(homeCache)) {
                    return homeCache;
                }
            } catch (IOException ignored) {
                // Fall back to java.io.tmpdir below.
            }
        }
        return Path.of(System.getProperty("java.io.tmpdir"), "krispmc-cache");
    }

    private static Path resolveWritableCacheDir(Path cacheRoot, String versionPrefix) throws IOException {
        Path candidate = cacheRoot.resolve(versionPrefix);
        try {
            Files.createDirectories(candidate);
            if (Files.isWritable(candidate)) {
                return candidate;
            }
        } catch (IOException ignored) {
            // Fall back to java.io.tmpdir.
        }
        Path tmpFallback = Path.of(System.getProperty("java.io.tmpdir"), "krispmc-cache", versionPrefix);
        Files.createDirectories(tmpFallback);
        return tmpFallback;
    }

    private static Map<String, String> parseManifest(byte[] bytes) throws IOException {
        String content = new String(bytes, StandardCharsets.UTF_8);
        Map<String, String> hashes = new HashMap<>();
        for (String line : content.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] parts = trimmed.split("\\s+", 2);
            if (parts.length != 2 || !REQUIRED_FILES.contains(parts[1])) {
                continue;
            }
            String filename = parts[1];
            String digest = parts[0];
            if (!SHA256_PATTERN.matcher(digest).matches()) {
                throw new IOException("Invalid SHA-256 for bundled " + filename);
            }
            if (hashes.putIfAbsent(filename, digest) != null) {
                throw new IOException("Duplicate SHA-256 for bundled " + filename);
            }
        }
        for (String filename : REQUIRED_FILES) {
            if (!hashes.containsKey(filename)) {
                throw new IOException("Missing SHA-256 for bundled " + filename + " in " + MANIFEST_SHA256);
            }
        }
        return hashes;
    }

    private static Path extractAndVerify(ClassLoader loader, Path targetDir, String filename, String expectedSha256)
            throws IOException {
        Path destination = targetDir.resolve(filename);
        if (Files.isRegularFile(destination)) {
            String existingHash = sha256Hex(Files.readAllBytes(destination));
            if (existingHash.equalsIgnoreCase(expectedSha256)) {
                return destination;
            }
        }
        byte[] bytes = readResourceBytes(loader, RESOURCE_PREFIX + filename);
        verifyDigest(bytes, filename, expectedSha256);
        writeAtomically(destination, bytes);
        return destination;
    }

    private static void verifyDigest(byte[] bytes, String filename, String expectedSha256) throws IOException {
        if (!sha256Hex(bytes).equalsIgnoreCase(expectedSha256)) {
            throw new IOException("SHA-256 mismatch for bundled " + filename);
        }
    }

    private static void writeAtomically(Path destination, byte[] content) throws IOException {
        Path tmp = Files.createTempFile(destination.getParent(), destination.getFileName().toString(), ".tmp");
        try {
            Files.write(tmp, content);
            Files.move(tmp, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException | RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private static byte[] readResourceBytes(ClassLoader loader, String resourcePath) throws IOException {
        try (InputStream in = loader.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IOException("Missing bundled native resource: " + resourcePath);
            }
            return in.readAllBytes();
        }
    }

    static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
