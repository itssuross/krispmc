package dev.krispmc.fabric;

import dev.krispmc.core.KrispBootstrap;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

import java.nio.file.Path;

/**
 * Fabric pre-launch entrypoint running before {@code Main.main()} and {@code VK.create()}.
 */
public final class KrispPreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        Path configDirectory;
        try {
            // Knot has set the game directory; getConfigDir() would also create the directory.
            configDirectory = FabricLoader.getInstance().getGameDir().resolve("config");
        } catch (IllegalStateException unavailable) {
            configDirectory = null;
        }
        KrispBootstrap.init(configDirectory);
    }
}
