package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.nowcent.homelab.minecraftclient.performance.AtlasBatch;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SpriteContents.class, remap = false)
abstract class AtlasSpriteMixin {
    @Shadow @Final private int width;
    @Shadow @Final private int height;
    @Shadow public NativeImage[] byMipLevel;

    @Inject(method = "upload(IIII[Lcom/mojang/blaze3d/platform/NativeImage;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$upload(int x, int y, int sx, int sy, NativeImage[] images, CallbackInfo ci) {
        NativeImage image = byMipLevel.length == 1 && images.length == 1 ? images[0] : null;
        if (AtlasBatch.append(image, x, y, sx, sy, width, height)) ci.cancel();
    }
}
