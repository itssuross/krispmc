package dev.krispmc.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KrispExtractorTest {

    @Test
    void extractsVerifiesSha256AndRewritesAbsoluteLibraryPath(@TempDir Path tempDir) throws IOException {
        byte[] vulkanBytes = "fake-libvulkan-1-dylib".getBytes(StandardCharsets.UTF_8);
        byte[] kosmicBytes = "fake-libvulkan-kosmickrisp-dylib".getBytes(StandardCharsets.UTF_8);
        String icdTemplate = """
                {
                  "file_format_version": "1.0.0",
                  "ICD": {
                    "library_path": "../../../lib/libvulkan_kosmickrisp.dylib",
                    "api_version": "1.3.296"
                  }
                }
                """;
        byte[] icdBytes = icdTemplate.getBytes(StandardCharsets.UTF_8);

        String manifest = String.join("\n",
                KrispExtractor.sha256Hex(vulkanBytes) + "  " + KrispExtractor.LIB_VULKAN,
                KrispExtractor.sha256Hex(kosmicBytes) + "  " + KrispExtractor.LIB_KOSMICKRISP,
                KrispExtractor.sha256Hex(icdBytes) + "  " + KrispExtractor.ICD_JSON
        );

        ClassLoader loader = fakeLoader(Map.of(
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.LIB_VULKAN, vulkanBytes,
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.LIB_KOSMICKRISP, kosmicBytes,
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.ICD_JSON, icdBytes,
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.MANIFEST_SHA256, manifest.getBytes(StandardCharsets.UTF_8)
        ));

        KrispExtractor.ExtractedNatives extracted = KrispExtractor.extract(tempDir, loader);

        assertTrue(Files.isRegularFile(extracted.libVulkanPath()));
        assertTrue(Files.isRegularFile(extracted.kosmicKrispPath()));
        assertTrue(Files.isRegularFile(extracted.icdJsonPath()));

        String expectedAbsDylib = extracted.kosmicKrispPath().toAbsolutePath().toString();
        String rewrittenJson = Files.readString(extracted.icdJsonPath(), StandardCharsets.UTF_8);
        assertTrue(rewrittenJson.contains("\"library_path\": \"" + expectedAbsDylib + "\""),
                "Expected absolute library_path in ICD JSON, got:\n" + rewrittenJson);
    }

    @Test
    void rejectsSha256Mismatch(@TempDir Path tempDir) {
        byte[] vulkanBytes = "actual-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] kosmicBytes = "kosmic-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] icdBytes = "{\"ICD\":{\"library_path\":\"x\"}}".getBytes(StandardCharsets.UTF_8);
        String badManifest = "0000000000000000000000000000000000000000000000000000000000000000  " + KrispExtractor.LIB_VULKAN + "\n"
                + KrispExtractor.sha256Hex(kosmicBytes) + "  " + KrispExtractor.LIB_KOSMICKRISP + "\n";

        ClassLoader loader = fakeLoader(Map.of(
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.LIB_VULKAN, vulkanBytes,
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.LIB_KOSMICKRISP, kosmicBytes,
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.ICD_JSON, icdBytes,
                KrispExtractor.RESOURCE_PREFIX + KrispExtractor.MANIFEST_SHA256, badManifest.getBytes(StandardCharsets.UTF_8)
        ));

        IOException ex = assertThrows(IOException.class, () -> KrispExtractor.extract(tempDir, loader));
        assertEquals("SHA-256 mismatch for bundled " + KrispExtractor.LIB_VULKAN, ex.getMessage());
    }

    private static ClassLoader fakeLoader(Map<String, byte[]> resources) {
        return new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                byte[] data = resources.get(name);
                return data != null ? new ByteArrayInputStream(data) : null;
            }
        };
    }
}
