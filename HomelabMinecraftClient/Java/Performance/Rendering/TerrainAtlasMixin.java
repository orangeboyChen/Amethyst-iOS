package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import com.nowcent.homelab.minecraftclient.performance.AtlasBatch;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TextureAtlas.class, remap = false)
abstract class TerrainAtlasMixin {
    @WrapMethod(method = "cycleAnimationFrames")
    private void homelab$animate(Operation<Void> original) {
        int previous = AtlasBatch.begin((TextureAtlas)(Object)this);
        try { original.call(); } finally { AtlasBatch.end(previous); }
    }

    // Replace empty storage before Minecraft populates the block atlas. Later
    // animated sprite uploads then reach both renderers through the same image.
    @Inject(method = "upload", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lcom/mojang/blaze3d/platform/TextureUtil;prepareImage(IIII)V"), require = 1)
    private void homelab$shareAtlas(SpriteLoader.Preparations sprites, CallbackInfo ci) {
        TextureAtlas atlas = (TextureAtlas)(Object)this;
        if (MetalOutput.TERRAIN && TextureAtlas.LOCATION_BLOCKS.equals(atlas.location()))
            MetalOutput.terrain(-3, sprites.mipLevel() == 0 ? atlas.getId() : 0);
    }
}
