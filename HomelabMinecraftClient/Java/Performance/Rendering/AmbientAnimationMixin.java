package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ClientCatchUp;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientLevel", remap = false)
abstract class AmbientAnimationMixin {
    @Unique
    private static final boolean homelab$reduceAmbient =
        System.getProperty("java.vm.name", "").contains("Zero")
            && !Boolean.getBoolean("homelab.fullAmbientAnimations");

    // 1.21.1 samples two random blocks per iteration for local visual effects.
    // Keep both radii and the normal tick cadence. Never modify server block ticks.
    @ModifyConstant(method = "animateTick(III)V", constant = @Constant(intValue = 667),
                    require = 1, allow = 1, remap = false)
    private int homelab$ambientSamples(int original) {
        if (!homelab$reduceAmbient) return original;
        // Avoid generating multiple frames of extra ambient particles at once.
        return ClientCatchUp.extraStep() ? 8 : 84;
    }
}
