package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.AtlasBatch;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import com.nowcent.homelab.minecraftclient.performance.LightGridBatch;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LightTexture.class, remap = false)
abstract class TerrainLightMixin {
    @Shadow @Final private DynamicTexture lightTexture;

    @Shadow @Final private NativeImage lightPixels;
    @Shadow @Final private GameRenderer renderer;
    @Shadow private float blockLightRedFlicker;
    @Unique private boolean homelab$filled;

    @Inject(method = "updateLightTexture", at = @At("HEAD"), require = 1)
    private void homelab$resetGrid(float partial, CallbackInfo ci) {
        homelab$filled = false;
    }

    // Only skip the nested pixel loop. Preserve the original tick gate,
    // sky and vision calculation, profiler, upload and mod return hooks.
    @Inject(method = "updateLightTexture", locals = LocalCapture.CAPTURE_FAILSOFT, require = 0,
        at = @At(value = "INVOKE_ASSIGN", ordinal = 0,
            target = "Lorg/joml/Vector3f;lerp(Lorg/joml/Vector3fc;F)Lorg/joml/Vector3f;"))
    private void homelab$fillGrid(float partial, CallbackInfo ci, ClientLevel level, float skyDarken,
             float sky, float effectScale, float darkGamma, float darkness, float water, float night, Vector3f tint) {
        if (lightPixels.getWidth() != 16 || lightPixels.getHeight() != 16
                || lightPixels.format() != NativeImage.Format.RGBA) return;
        long pixels = ((LightImageAccess)(Object)lightPixels).homelab$lightAddress();
        homelab$filled = LightGridBatch.update(pixels, level, renderer, partial,
            sky, blockLightRedFlicker + 1.5f, tint, night, darkness, darkGamma);
    }

    @ModifyConstant(method = "updateLightTexture", constant = @Constant(intValue = 16, ordinal = 0),
                    require = 1, allow = 1)
    private int homelab$gridRows(int rows) {
        return homelab$filled ? 0 : rows;
    }

    @Redirect(method = "updateLightTexture", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"), require = 0)
    private void homelab$uploadGrid(DynamicTexture texture) {
        if (!homelab$filled || texture != lightTexture || !AtlasBatch.light(texture, lightPixels)) texture.upload();
    }

    @Inject(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"), require = 1)
    private void homelab$shareLight(CallbackInfo ci) {
        if (MetalOutput.TERRAIN) MetalOutput.terrain(-4, lightTexture.getId());
    }
}
