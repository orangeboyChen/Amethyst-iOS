package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.client.render.vertex.buffer.BufferBuilderExtension;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BakedGlyph.class, priority = 1100, remap = false)
abstract class MetalGlyphMixin {
    @Shadow @Final private float left, right, up, down;
    @Shadow @Final private float u0, u1, v0, v1;

    // Run before Sodium's cancellable HEAD callback. Leave it in charge
    // whenever the batch cannot accept this exact 28-byte glyph layout.
    @Inject(method = "render(ZFFLorg/joml/Matrix4f;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFI)V",
            at = @At("HEAD"), order = 900, cancellable = true, require = 0, allow = 1)
    private void homelab$glyph(boolean italic, float x, float y, Matrix4f matrix, VertexConsumer consumer,
                               float red, float green, float blue, float alpha, int light, CallbackInfo ci) {
        if (!(consumer instanceof BufferBuilderExtension builder) || consumer.getClass() != BufferBuilder.class
                || builder.sodium$getVertexFormat() != DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return;

        // Italic skew is relative to the glyph, independent of the line origin.
        float topShear = italic ? 1.0f - 0.25f * up : 0.0f;
        float bottomShear = italic ? 1.0f - 0.25f * down : 0.0f;
        if (MetalGeometry.glyph(consumer, matrix, x + left, x + right, y + up, y + down,
                topShear, bottomShear, u0, u1, v0, v1, ColorABGR.pack(red, green, blue, alpha), light)) {
            ci.cancel();
        }
    }
}
