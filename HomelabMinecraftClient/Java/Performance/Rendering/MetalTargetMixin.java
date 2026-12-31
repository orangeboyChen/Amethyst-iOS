package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MainTarget.class, remap = false)
abstract class MetalTargetMixin {
    @Inject(method = "createFrameBuffer(II)V", at = @At("RETURN"), require = 1)
    private void homelab$attach(CallbackInfo ci) {
        MetalOutput.use((MainTarget)(Object)this, false);
    }
}
