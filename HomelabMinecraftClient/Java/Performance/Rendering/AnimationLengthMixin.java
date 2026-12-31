package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Mth.class, remap = false)
abstract class AnimationLengthMixin {
    // Preserve both vanilla and modded movement deltas. Only the final
    // double square root uses the packaged JOML bridge and its Java fallback.
    @Redirect(method = {"length(DD)D", "length(DDD)D"}, require = 2, allow = 2,
        at = @At(value = "INVOKE", target = "Ljava/lang/Math;sqrt(D)D"))
    private static double homelab$lengthRoot(double squared) {
        return org.joml.Math.sqrt(squared);
    }
}
