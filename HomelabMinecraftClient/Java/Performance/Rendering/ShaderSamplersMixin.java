package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = ShaderInstance.class, remap = false)
abstract class ShaderSamplersMixin {
    @Unique private static final String[] homelab$names = {
        "Sampler0", "Sampler1", "Sampler2", "Sampler3", "Sampler4", "Sampler5",
        "Sampler6", "Sampler7", "Sampler8", "Sampler9", "Sampler10", "Sampler11"
    };

    @Shadow @Final private List<String> samplerNames;
    @Unique private int homelab$slots = -1;

    // Shader reloads can change active texture units on an existing instance.
    // Resolve the mask lazily after all updateLocations hooks have completed.
    @Inject(method = "updateLocations", at = @At("HEAD"), require = 1)
    private void homelab$invalidateSlots(CallbackInfo ci) {
        homelab$slots = -1;
    }

    // Replace only the 1.21.1 sampler loop. Preserve setSampler hooks and
    // leave custom shader implementations in control of their own bindings.
    @ModifyConstant(method = "setDefaultUniforms", constant = @Constant(intValue = 12),
                    require = 1, allow = 1)
    private int homelab$bindTextures(int count) {
        ShaderInstance shader = (ShaderInstance)(Object)this;
        if (!HudBatch.enabled || shader.getClass() != ShaderInstance.class) return count;
        if (homelab$slots < 0) {
            int active = 0;
            for (int i = 0; i < count; i++) {
                if (samplerNames.contains(homelab$names[i])) active |= 1 << i;
            }
            homelab$slots = active;
        }
        for (int mask = homelab$slots; mask != 0; mask &= mask - 1) {
            int i = Integer.numberOfTrailingZeros(mask);
            shader.setSampler(homelab$names[i], RenderSystem.getShaderTexture(i));
        }
        return 0;
    }
}
