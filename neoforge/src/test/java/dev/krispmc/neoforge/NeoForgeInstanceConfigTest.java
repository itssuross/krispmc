package dev.krispmc.neoforge;

import dev.krispmc.client.InstanceConfigTest;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class NeoForgeInstanceConfigTest extends InstanceConfigTest {
    @Override
    protected void selectGameDirectory(Path gameDir) {
        FMLPaths.loadAbsolutePaths(gameDir);
    }

    @Override
    protected void invokeHook() {
        new KrispMixinPlugin().onLoad("dev.krispmc.mixin");
    }
}
