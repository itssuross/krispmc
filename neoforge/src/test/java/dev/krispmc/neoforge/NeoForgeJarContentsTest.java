package dev.krispmc.neoforge;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class NeoForgeJarContentsTest {

    private static final List<String> REQUIRED_ENTRIES = List.of(
            "dev/krispmc/core/KrispBootstrap.class",
            "dev/krispmc/core/KrispConfig.class",
            "dev/krispmc/core/KrispExtractor.class",
            "dev/krispmc/core/KrispNativeEnv.class",
            "dev/krispmc/core/KrispPlatform.class",
            "dev/krispmc/neoforge/KrispMixinPlugin.class",
            "dev/krispmc/neoforge/KrispNeoForgeMod.class",
            "dev/krispmc/mixin/PreferredGraphicsApiMixin.class",
            "dev/krispmc/client/GraphicsBackendOrder.class",
            "META-INF/neoforge.mods.toml",
            "natives/macos-arm64/libvulkan.1.dylib",
            "natives/macos-arm64/libvulkan_kosmickrisp.dylib",
            "natives/macos-arm64/libkosmickrisp_icd.json",
            "natives/macos-arm64/manifest.sha256",
            "THIRD_PARTY_NOTICES.md",
            "LICENSE"
    );

    @Test
    void releaseJarIsSelfContained() throws IOException {
        Path jarPath = Path.of(System.getProperty("krispmc.jar"));
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            for (String entry : REQUIRED_ENTRIES) {
                assertNotNull(zip.getEntry(entry), "Missing required JAR entry: " + entry);
            }
        }
    }
}
