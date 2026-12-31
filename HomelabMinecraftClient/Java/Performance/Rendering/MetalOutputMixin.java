package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderTarget.class, remap = false)
abstract class MetalOutputMixin {
    @Inject(method = "createBuffers(IIZ)V", at = @At("RETURN"), require = 1)
    private void homelab$resize(CallbackInfo ci) {
        MetalOutput.use((RenderTarget)(Object)this, false);
    }

    // The two-argument overload always requests blending. Intercept this
    // entry before Sodium or Veil can finish the inner blit and cancel it.
    @Inject(method = "blitToScreen(II)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$present(int width, int height, CallbackInfo ci) {
        RenderTarget self = (RenderTarget)(Object)this;
        if (self.viewWidth == self.width && self.viewHeight == self.height &&
            MetalOutput.use(self, true)) ci.cancel();
    }
}
