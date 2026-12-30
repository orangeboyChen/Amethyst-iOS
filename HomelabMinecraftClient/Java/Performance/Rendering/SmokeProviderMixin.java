package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ClientCatchUp;
import com.nowcent.homelab.minecraftclient.performance.SmokeBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CampfireSmokeParticle.CosyProvider.class, remap = false)
abstract class SmokeProviderMixin {
    // A null provider result is ParticleEngine's normal no-particle path.
    // Keep the original lifetime, motion and collision of every admitted puff.
    @Inject(method = "createParticle(Lnet/minecraft/core/particles/SimpleParticleType;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDD)Lnet/minecraft/client/particle/Particle;",
        at = @At("RETURN"), cancellable = true, require = 1)
    private void homelab$limitSmoke(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                    double dx, double dy, double dz, CallbackInfoReturnable<Particle> ci) {
        Particle particle = ci.getReturnValue();
        if (type != ParticleTypes.CAMPFIRE_COSY_SMOKE || level != SmokeBudget.SOURCE.get()
                || particle == null || particle.getClass() != CampfireSmokeParticle.class) return;
        if (ClientCatchUp.extraStep() || !SmokeBudget.DISTANT.admit(particle, Particle::isAlive))
            ci.setReturnValue(null);
    }
}
