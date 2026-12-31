package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Vec3.class, remap = false)
abstract class WheelMountDistanceMixin {
    // Wheel suspension measures ray hits both in world and local space.
    // Keep Vec3's exact subtraction and accumulation order. The packaged
    // JOML bridge falls back for unsupported values and missing native code.
    @Redirect(method = "distanceTo", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Ljava/lang/Math;sqrt(D)D"))
    private double homelab$distanceRoot(double squared) {
        return org.joml.Math.sqrt(squared);
    }
}
