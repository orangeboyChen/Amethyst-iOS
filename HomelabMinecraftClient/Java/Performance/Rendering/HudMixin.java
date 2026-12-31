package com.nowcent.homelab.minecraftclient.performance.mixin;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Gui.class, remap = false)
abstract class HudMixin {
    @Inject(method = "renderArmor", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;enableBlend()V"), require = 1)
    private static void homelab$beginArmor(CallbackInfo ci) {
        HudBatch.active = HudBatch.enabled;
    }

    @Inject(method = "renderArmor", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;disableBlend()V"), require = 1)
    private static void homelab$endArmor(CallbackInfo ci) {
        HudBatch.active = false;
        HudBatch.flush();
    }

    @Inject(method = {"renderHearts", "renderFood"}, at = @At("HEAD"))
    private void homelab$begin(CallbackInfo ci) {
        HudBatch.active = HudBatch.enabled;
    }

    @Inject(method = {"renderHearts", "renderFood"}, at = @At("RETURN"))
    private void homelab$end(CallbackInfo ci) {
        HudBatch.active = false;
        HudBatch.flush();
    }
}
