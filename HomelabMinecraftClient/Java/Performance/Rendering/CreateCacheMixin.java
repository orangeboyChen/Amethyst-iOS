package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "com.simibubi.create.CreateClient", remap = false)
abstract class CreateCacheMixin {
    // This timed compartment holds contraption meshes. A one-second expiry
    // can evict a carriage before the next frame finishes building its peers.
    @ModifyArg(method = "clientInit", index = 1, require = 1, allow = 1,
        at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/render/SuperByteBufferCache;registerCompartment(Lnet/createmod/catnip/render/SuperByteBufferCache$Compartment;J)V"))
    private static long homelab$meshLifetime(long ticks) {
        return HudBatch.enabled ? Math.max(200L, ticks) : ticks;
    }
}
