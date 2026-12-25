package dev.krispmc.fabric;

import dev.krispmc.client.InstanceConfigTest;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.game.GameProvider;

import java.lang.reflect.Proxy;
import java.nio.file.Path;

public final class FabricInstanceConfigTest extends InstanceConfigTest {
    @Override
    protected void selectGameDirectory(Path gameDir) {
        GameProvider provider = (GameProvider) Proxy.newProxyInstance(
                GameProvider.class.getClassLoader(), new Class<?>[]{GameProvider.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getLaunchDirectory")) {
                        return gameDir;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        FabricLoaderImpl.INSTANCE.setGameProvider(provider);
    }

    @Override
    protected void invokeHook() {
        new KrispPreLaunch().onPreLaunch();
    }
}
