package dev.krispmc.fabric;

import dev.krispmc.core.KrispPlatform;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Minimal Fabric client entrypoint for KrispMC.
 */
public final class KrispClientMod implements ClientModInitializer {
    public static final String MOD_ID = "krispmc";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        LOGGER.info("KrispMC initialized (supportedHost={})", KrispPlatform.isSupportedHost());
    }
}
