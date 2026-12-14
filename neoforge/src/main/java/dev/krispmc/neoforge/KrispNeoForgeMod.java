package dev.krispmc.neoforge;

import dev.krispmc.core.KrispPlatform;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Minimal NeoForge client mod entrypoint for KrispMC.
 */
@Mod(value = KrispNeoForgeMod.MOD_ID, dist = Dist.CLIENT)
public final class KrispNeoForgeMod {
    public static final String MOD_ID = "krispmc";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public KrispNeoForgeMod() {
        LOGGER.info("KrispMC NeoForge initialized (supportedHost={})", KrispPlatform.isSupportedHost());
    }
}
