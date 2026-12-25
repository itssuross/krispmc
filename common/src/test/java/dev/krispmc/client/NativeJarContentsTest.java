package dev.krispmc.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeJarContentsTest {

    private static final String NATIVE_DIR = "natives/macos-arm64/";
    private static final String LICENSE_DIR = "META-INF/licenses/vulkan-sdk/";
    private static final List<String> NATIVE_FILES = List.of(
            "libkosmickrisp_icd.json", "libvulkan.1.dylib", "libvulkan_kosmickrisp.dylib"
    );

    @Test
    void shipsReviewedLicenseAndNoticeBytes() throws Exception {
        try (ZipFile jar = openJar();
             var reviewedHashes = getClass().getResourceAsStream("/krispmc-vulkan-sdk-licenses.sha256")) {
            assertNotNull(reviewedHashes);
            String manifest = new String(reviewedHashes.readAllBytes(), StandardCharsets.UTF_8);
            List<String> expected = verifyHashes(jar, "", manifest);
            assertTrue(expected.contains("THIRD_PARTY_NOTICES.md"));
            List<String> licenseFiles = jar.stream()
                    .filter(entry -> !entry.isDirectory())
                    .map(entry -> entry.getName())
                    .filter(name -> name.startsWith(LICENSE_DIR) || name.equals("THIRD_PARTY_NOTICES.md"))
                    .sorted()
                    .toList();
            assertEquals(expected, licenseFiles);
            assertArrayEquals(Files.readAllBytes(Path.of(System.getProperty("krispmc.projectLicense"))),
                    readEntry(jar, "LICENSE"), "KrispMC's original MIT license");
        }
    }

    @Test
    void shipsOnlyVerifiedNativePayload() throws Exception {
        try (ZipFile jar = openJar()) {
            assertEquals(NATIVE_FILES, verifyHashes(jar, NATIVE_DIR,
                    new String(readEntry(jar, NATIVE_DIR + "manifest.sha256"), StandardCharsets.UTF_8)));

            // Check the whole archive for native payloads and build/installer metadata.
            List<String> nativeEntries = jar.stream()
                    .filter(entry -> !entry.isDirectory())
                    .map(entry -> entry.getName())
                    .filter(name -> name.startsWith("natives/") || name.endsWith(".dylib")
                            || name.endsWith(".sdk-cache") || name.endsWith(".zip")
                            || name.endsWith(".7z") || name.contains(".app/"))
                    .sorted()
                    .toList();
            assertEquals(List.of(NATIVE_DIR + "libkosmickrisp_icd.json", NATIVE_DIR + "libvulkan.1.dylib",
                    NATIVE_DIR + "libvulkan_kosmickrisp.dylib", NATIVE_DIR + "manifest.sha256"), nativeEntries);
        }
    }

    private static List<String> verifyHashes(ZipFile jar, String prefix, String manifest)
            throws IOException, NoSuchAlgorithmException {
        var digest = MessageDigest.getInstance("SHA-256");
        var filenames = new ArrayList<String>();
        for (String line : manifest.lines().toList()) {
            String[] fields = line.split("  ", 2);
            assertEquals(2, fields.length, "Malformed hash record: " + line);
            String filename = fields[1];
            String entry = prefix + filename;
            assertEquals(fields[0], HexFormat.of().formatHex(digest.digest(readEntry(jar, entry))), entry);
            filenames.add(filename);
        }
        return filenames.stream().sorted().toList();
    }

    private static ZipFile openJar() throws IOException {
        return new ZipFile(System.getProperty("krispmc.jar"));
    }

    private static byte[] readEntry(ZipFile jar, String name) throws IOException {
        var entry = jar.getEntry(name);
        assertNotNull(entry, "Missing JAR entry: " + name);
        try (var input = jar.getInputStream(entry)) {
            return input.readAllBytes();
        }
    }
}
