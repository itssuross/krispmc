package dev.krispmc.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static dev.krispmc.core.KrispExtractor.ICD_JSON;
import static dev.krispmc.core.KrispExtractor.LIB_KOSMICKRISP;
import static dev.krispmc.core.KrispExtractor.LIB_VULKAN;
import static dev.krispmc.core.KrispExtractor.MANIFEST_SHA256;
import static dev.krispmc.core.KrispExtractor.RESOURCE_PREFIX;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KrispExtractorTest {
    private static final String WRONG_DIGEST = "0".repeat(64);
    private static final String ICD_TEMPLATE = """
            {
              "file_format_version": "1.0.0",
              "ICD": {
                "library_path": "../../../lib/libvulkan_kosmickrisp.dylib",
                "api_version": "1.3.296"
              }
            }
            """;

    @TempDir
    Path cacheRoot;

    private final Map<String, byte[]> resources = new HashMap<>(Map.of(
            LIB_VULKAN, utf8("fake-libvulkan"),
            LIB_KOSMICKRISP, utf8("fake-kosmickrisp"),
            ICD_JSON, utf8(ICD_TEMPLATE)
    ));

    @Test
    void extractsAndKeysCacheFromTheOnlyManifestRead() throws IOException {
        String manifest = validManifest();
        resources.put(MANIFEST_SHA256, utf8(manifest));
        ClassLoader loader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if (name.equals(RESOURCE_PREFIX + MANIFEST_SHA256)) {
                    byte[] data = resources.remove(MANIFEST_SHA256);
                    return new ByteArrayInputStream(data != null ? data : utf8(manifest + "# second read\n"));
                }
                return resourceStream(name);
            }
        };

        KrispExtractor.ExtractedNatives extracted = KrispExtractor.extract(cacheRoot, loader);

        assertEquals(cacheRoot.resolve(KrispExtractor.sha256Hex(utf8(manifest)).substring(0, 12)),
                extracted.icdJsonPath().getParent());
        assertArrayEquals(resources.get(LIB_VULKAN), Files.readAllBytes(extracted.libVulkanPath()));
        assertArrayEquals(resources.get(LIB_KOSMICKRISP), Files.readAllBytes(extracted.kosmicKrispPath()));
        assertRewrittenIcd(extracted, ICD_TEMPLATE);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIB_VULKAN, LIB_KOSMICKRISP, ICD_JSON})
    void rejectsMissingDigest(String name) {
        assertRejectedBeforePublishing(validManifest().replace(record(name), ""), name);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIB_VULKAN, LIB_KOSMICKRISP, ICD_JSON})
    void rejectsMalformedDigest(String name) {
        for (String digest : new String[] {"0".repeat(63), "g".repeat(64), "0".repeat(65)}) {
            assertRejectedBeforePublishing(validManifest().replace(record(name), digest + "  " + name + "\n"),
                    "Invalid SHA-256 for bundled " + name);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {LIB_VULKAN, LIB_KOSMICKRISP, ICD_JSON})
    void rejectsDuplicateDigests(String name) {
        assertRejectedBeforePublishing(validManifest() + record(name), "Duplicate SHA-256 for bundled " + name);
        assertRejectedBeforePublishing(WRONG_DIGEST + "  " + name + "\n" + validManifest(),
                "Duplicate SHA-256 for bundled " + name);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIB_VULKAN, LIB_KOSMICKRISP, ICD_JSON})
    void rejectsPathAliasInPlaceOfRequiredName(String name) {
        assertRejectedBeforePublishing(validManifest().replace("  " + name + "\n", "  subdir/" + name + "\n"),
                name);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIB_VULKAN, LIB_KOSMICKRISP, ICD_JSON})
    void rejectsSha256Mismatch(String name) {
        resources.put(MANIFEST_SHA256, utf8(validManifest().replace(record(name), WRONG_DIGEST + "  " + name + "\n")));
        IOException failure = assertThrows(IOException.class, this::extract);
        assertEquals("SHA-256 mismatch for bundled " + name, failure.getMessage());
        assertNoPublishedIcd();
    }

    @Test
    void mismatchingBundledIcdDoesNotOverwriteWarmCache() throws IOException {
        resources.put(MANIFEST_SHA256, utf8(validManifest()));
        Path cachedIcd = extract().icdJsonPath();
        byte[] published = Files.readAllBytes(cachedIcd);
        resources.put(ICD_JSON, utf8(ICD_TEMPLATE.replace("1.3.296", "9.9.999")));

        IOException failure = assertThrows(IOException.class, this::extract);

        assertEquals("SHA-256 mismatch for bundled " + ICD_JSON, failure.getMessage());
        assertArrayEquals(published, Files.readAllBytes(cachedIcd));
    }

    @Test
    void reusesValidDylibAndRepairsCorruptCachedFiles() throws IOException {
        resources.put(MANIFEST_SHA256, utf8(validManifest()));
        KrispExtractor.ExtractedNatives first = extract();
        resources.remove(LIB_VULKAN); // A cache hit must not read this bundled dylib.
        Files.writeString(first.kosmicKrispPath(), "corrupt");
        Files.writeString(first.icdJsonPath(), "corrupt");

        assertEquals(first, extract());
        assertArrayEquals(resources.get(LIB_KOSMICKRISP), Files.readAllBytes(first.kosmicKrispPath()));
        assertRewrittenIcd(first, ICD_TEMPLATE);
    }

    @Test
    void validManifestUpdateUsesNewCacheDirectory() throws IOException {
        resources.put(MANIFEST_SHA256, utf8(validManifest()));
        KrispExtractor.ExtractedNatives first = extract();
        String updatedIcd = ICD_TEMPLATE.replace("1.3.296", "1.4.0");
        resources.put(ICD_JSON, utf8(updatedIcd));
        String updatedDigest = KrispExtractor.sha256Hex(resources.get(ICD_JSON)).toUpperCase(Locale.ROOT);
        resources.put(MANIFEST_SHA256, utf8(record(LIB_VULKAN) + record(LIB_KOSMICKRISP)
                + updatedDigest + "  " + ICD_JSON + "\n"));

        KrispExtractor.ExtractedNatives updated = extract();

        assertNotEquals(first.icdJsonPath().getParent(), updated.icdJsonPath().getParent());
        assertRewrittenIcd(updated, updatedIcd);
        assertRewrittenIcd(first, ICD_TEMPLATE);
    }

    private void assertRejectedBeforePublishing(String manifest, String expectedMessage) {
        resources.put(MANIFEST_SHA256, utf8(manifest));
        IOException failure = assertThrows(IOException.class, this::extract);
        assertTrue(failure.getMessage().contains(expectedMessage), failure::getMessage);
        assertNoPublishedIcd();
    }

    private void assertNoPublishedIcd() {
        String prefix = KrispExtractor.sha256Hex(resources.get(MANIFEST_SHA256)).substring(0, 12);
        assertFalse(Files.exists(cacheRoot.resolve(prefix).resolve(ICD_JSON)));
    }

    private static void assertRewrittenIcd(KrispExtractor.ExtractedNatives extracted, String template)
            throws IOException {
        assertEquals(template.replace("../../../lib/" + LIB_KOSMICKRISP,
                extracted.kosmicKrispPath().toAbsolutePath().toString()), Files.readString(extracted.icdJsonPath()));
    }

    private String validManifest() {
        return record(LIB_VULKAN) + record(LIB_KOSMICKRISP) + record(ICD_JSON);
    }

    private String record(String name) {
        return KrispExtractor.sha256Hex(resources.get(name)) + "  " + name + "\n";
    }

    private KrispExtractor.ExtractedNatives extract() throws IOException {
        return KrispExtractor.extract(cacheRoot, new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                return resourceStream(name);
            }
        });
    }

    private InputStream resourceStream(String path) {
        byte[] data = resources.get(path.substring(RESOURCE_PREFIX.length()));
        return data == null ? null : new ByteArrayInputStream(data);
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
