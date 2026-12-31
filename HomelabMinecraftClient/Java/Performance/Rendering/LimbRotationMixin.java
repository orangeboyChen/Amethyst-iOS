package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.LimbRotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.api.math.MatrixHelper", remap = false)
abstract class LimbRotationMixin {
    @Unique private static final boolean homelab$limbs = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableLimbRotation");

    @Inject(method = "rotateZYX", at = @At("HEAD"), cancellable = true, require = 1)
    private static void homelab$rotateLimb(PoseStack.Pose pose, float z, float y, float x, CallbackInfo ci) {
        if (homelab$limbs && z == 0f && y == 0f && LimbRotation.apply(pose.pose(), pose.normal(), x))
            ci.cancel();
    }
}
