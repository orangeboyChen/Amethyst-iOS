package com.nowcent.homelab.minecraftclient.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.gl.GlCompat", remap = false)
abstract class FlywheelCompatMixin {
    // tinygl4angle advertises desktop GL 3.3, but lacks glTexBuffer for
    // instanced lighting and the compute support required by indirect draws.
    // Let Flywheel select its normal fallback without changing the player's config.
    @Inject(method = {"isInstancingSupported()Z", "isIndirectSupported()Z"},
            at = @At("HEAD"), cancellable = true, require = 2)
    private static void homelab$checkBackend(CallbackInfoReturnable<Boolean> result) {
        if ("libtinygl4angle.dylib".equals(System.getProperty("org.lwjgl.opengl.libname"))) {
            result.setReturnValue(false);
        }
    }
}
