package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.QuadCache;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = BlockModel.class, remap = false)
abstract class BlockModelMixin {
    @Redirect(method = "bakeFace", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/block/model/FaceBakery;bakeQuad(Lorg/joml/Vector3f;Lorg/joml/Vector3f;Lnet/minecraft/client/renderer/block/model/BlockElementFace;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;Lnet/minecraft/core/Direction;Lnet/minecraft/client/resources/model/ModelState;Lnet/minecraft/client/renderer/block/model/BlockElementRotation;Z)Lnet/minecraft/client/renderer/block/model/BakedQuad;"), require = 1)
    private static BakedQuad homelab$face(FaceBakery baker, Vector3f from, Vector3f to, BlockElementFace face,
            TextureAtlasSprite sprite, Direction side, ModelState state, BlockElementRotation rot, boolean shade) {
        return QuadCache.bake(baker, from, to, face, sprite, side, state, rot, shade);
    }
}
