package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.SmokeBudget;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ParticleEngine.class, remap = false)
abstract class SmokeResetMixin {
    // Level changes and resource reloads discard live queues without calling remove().
    @Inject(method = "clearParticles", at = @At("RETURN"), require = 1)
    private void homelab$clearSmoke(CallbackInfo ci) {
        SmokeBudget.DISTANT.clear();
    }
}
