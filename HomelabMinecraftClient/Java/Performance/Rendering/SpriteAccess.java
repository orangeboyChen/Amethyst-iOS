package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SpriteCoordinateExpander;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SpriteCoordinateExpander.class, remap = false)
public interface SpriteAccess {
    @Accessor("delegate") VertexConsumer homelab$delegate();
    @Accessor("sprite") TextureAtlasSprite homelab$sprite();
}
