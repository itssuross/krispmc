package dev.krispmc.mixin;

import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.backend.opengl.GlBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import dev.krispmc.client.GraphicsBackendOrder;
import dev.krispmc.core.KrispBootstrap;
import net.minecraft.client.PreferredGraphicsApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Promotes {@link VulkanBackend} ahead of {@link GlBackend} when {@link PreferredGraphicsApi#DEFAULT}
 * is active and KrispMC successfully initialized KosmicKrisp.
 */
@Mixin(PreferredGraphicsApi.class)
public abstract class PreferredGraphicsApiMixin {

    @Inject(method = "getBackendsToTry", at = @At("RETURN"), cancellable = true)
    private void krispmc$preferVulkanOnDefault(CallbackInfoReturnable<GpuBackend[]> cir) {
        GpuBackend[] original = cir.getReturnValue();
        GpuBackend[] preferred = GraphicsBackendOrder.preferVulkan(
                original, (PreferredGraphicsApi) (Object) this, KrispBootstrap.isActive());
        if (preferred != original) {
            cir.setReturnValue(preferred);
        }
    }
}
