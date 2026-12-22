package dev.krispmc.client;

import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.backend.opengl.GlBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import net.minecraft.client.PreferredGraphicsApi;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class GraphicsBackendOrderTest {

    private final GpuBackend gl = new GlBackend();
    private final GpuBackend vulkan = new VulkanBackend();

    @Test
    void promotesExistingVulkanBeforeOpenGlWithoutChangingInput() {
        GpuBackend[] input = {gl, vulkan};

        GpuBackend[] result = prefer(input);

        assertNotSame(input, result);
        assertOrder(result, vulkan, gl);
        assertOrder(input, gl, vulkan);
    }

    @Test
    void preservesThirdPartyBackendsBeforeBetweenAndAfter() {
        GpuBackend first = thirdPartyBackend();
        GpuBackend middle = thirdPartyBackend();
        GpuBackend last = thirdPartyBackend();
        GpuBackend[] input = {first, gl, middle, vulkan, last};

        assertOrder(prefer(input), first, vulkan, gl, middle, last);
        assertOrder(input, first, gl, middle, vulkan, last);
    }

    @Test
    void keepsOriginalArrayWhenVulkanIsAlreadyAheadOfOpenGl() {
        GpuBackend[] input = {thirdPartyBackend(), vulkan, thirdPartyBackend(), gl};

        assertSame(input, prefer(input));
    }

    @Test
    void keepsOriginalArrayWhenEitherBackendIsMissing() {
        GpuBackend[] noVulkan = {gl, thirdPartyBackend()};
        GpuBackend[] noOpenGl = {thirdPartyBackend(), vulkan};

        assertSame(noVulkan, prefer(noVulkan));
        assertSame(noOpenGl, prefer(noOpenGl));
    }

    @Test
    void keepsEmptyAndSingleBackendArrays() {
        GpuBackend[] empty = {};
        GpuBackend[] onlyOpenGl = {gl};
        GpuBackend[] onlyVulkan = {vulkan};

        assertSame(empty, prefer(empty));
        assertSame(onlyOpenGl, prefer(onlyOpenGl));
        assertSame(onlyVulkan, prefer(onlyVulkan));
    }

    @Test
    void keepsOriginalArrayWhenBootstrapIsInactive() {
        GpuBackend[] input = {gl, vulkan};

        assertSame(input, GraphicsBackendOrder.preferVulkan(input, PreferredGraphicsApi.DEFAULT, false));
        assertOrder(input, gl, vulkan);
    }

    @Test
    void respectsExplicitApiSelections() {
        GpuBackend[] input = {gl, vulkan};

        assertSame(input, GraphicsBackendOrder.preferVulkan(input, PreferredGraphicsApi.OPENGL, true));
        assertSame(input, GraphicsBackendOrder.preferVulkan(input, PreferredGraphicsApi.VULKAN, true));
        assertOrder(input, gl, vulkan);
    }

    private static GpuBackend[] prefer(GpuBackend[] backends) {
        return GraphicsBackendOrder.preferVulkan(backends, PreferredGraphicsApi.DEFAULT, true);
    }

    private static void assertOrder(GpuBackend[] actual, GpuBackend... expected) {
        assertEquals(expected.length, actual.length);
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], actual[i], "Backend at index " + i);
        }
    }

    private static GpuBackend thirdPartyBackend() {
        return (GpuBackend) Proxy.newProxyInstance(GpuBackend.class.getClassLoader(),
                new Class<?>[] {GpuBackend.class}, (proxy, method, args) -> {
                    throw new AssertionError("Unexpected backend method: " + method);
                });
    }
}
