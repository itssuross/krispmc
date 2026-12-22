package dev.krispmc.client;

import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.backend.opengl.GlBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import net.minecraft.client.PreferredGraphicsApi;

public final class GraphicsBackendOrder {

    private GraphicsBackendOrder() {
    }

    public static GpuBackend[] preferVulkan(
            GpuBackend[] backends, PreferredGraphicsApi selection, boolean active) {
        if (!active || selection != PreferredGraphicsApi.DEFAULT) {
            return backends;
        }

        int firstOpenGl = -1;
        for (int i = 0; i < backends.length; i++) {
            if (backends[i] instanceof VulkanBackend) {
                if (firstOpenGl < 0) {
                    return backends;
                }

                GpuBackend[] reordered = backends.clone();
                // Insert Vulkan just before OpenGL; all other entries keep their relative order.
                System.arraycopy(backends, firstOpenGl, reordered, firstOpenGl + 1, i - firstOpenGl);
                reordered[firstOpenGl] = backends[i];
                return reordered;
            }
            if (firstOpenGl < 0 && backends[i] instanceof GlBackend) {
                firstOpenGl = i;
            }
        }
        return backends;
    }
}
