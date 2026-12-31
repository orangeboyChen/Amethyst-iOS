package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Inventory Profiles Next draws one identical foreground sprite per enabled
// hotbar slot. Only batch that loop, never item stacks or inventory screens.
@Pseudo
@Mixin(targets = "org.anti_ad.mc.ipnext.event.autorefill.AutoRefillHandler", remap = false)
abstract class HotbarMixin {
    @Inject(method = "drawHotSprite", at = @At("HEAD"), require = 1)
    private void homelab$beginIndicators(CallbackInfo ci) {
        HudBatch.active = HudBatch.enabled;
    }

    @Inject(method = "drawHotSprite", at = @At("RETURN"), require = 1)
    private void homelab$endIndicators(CallbackInfo ci) {
        HudBatch.active = false;
        HudBatch.flushIndicators();
    }
}
