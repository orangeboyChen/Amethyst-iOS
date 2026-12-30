package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Vec3.class, remap = false)
abstract class VectorLengthMixin {
    @Redirect(method = {"length()D", "horizontalDistance()D"}, require = 2, allow = 2,
        at = @At(value = "INVOKE", target = "Ljava/lang/Math;sqrt(D)D"))
    private double homelab$vectorRoot(double squared) {
        return org.joml.Math.sqrt(squared);
    }
}
