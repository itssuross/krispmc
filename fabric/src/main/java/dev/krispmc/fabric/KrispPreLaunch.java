package dev.krispmc.fabric;

import dev.krispmc.core.KrispBootstrap;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Fabric pre-launch entrypoint running before {@code Main.main()} and {@code VK.create()}.
 */
public final class KrispPreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        KrispBootstrap.init();
    }
}
