package com.nowcent.homelab.minecraftclient.performance.mixin;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.mojang.blaze3d.vertex.PoseStack;

@Mixin(value = GuiGraphics.class, remap = false)
abstract class HudSpritesMixin {
    @Shadow public abstract PoseStack pose();

    @Inject(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$collect(ResourceLocation texture, int x, int right, int y, int bottom,
                               int z, float u, float u1, float v, float v1, CallbackInfo ci) {
        if (!HudBatch.active) return;
        HudBatch.quad(texture, pose().last().pose(), x, right, y, bottom, z, u, u1, v, v1);
        ci.cancel();
    }
}
