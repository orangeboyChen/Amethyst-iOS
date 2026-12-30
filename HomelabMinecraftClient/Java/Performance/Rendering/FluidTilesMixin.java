package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.FluidTiles;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.createmod.catnip.render.FluidRenderHelper", remap = false)
abstract class FluidTilesMixin {
    @Unique private static final boolean homelab$tilesEnabled = !Boolean.getBoolean("homelab.disableFluidTiles");
    @Unique private static FluidTiles homelab$tiles;

    @Inject(method = "renderTiledFace", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private static void homelab$tile(Direction face, float a, float b, float c, float d, float depth,
            VertexConsumer consumer, PoseStack stack, int light, int argb, TextureAtlasSprite sprite,
            float scale, CallbackInfo ci) {
        // Capturing uses a plain VertexConsumer and always reaches Catnip.
        if (!homelab$tilesEnabled || consumer.getClass() != BufferBuilder.class
                || sprite.getClass() != TextureAtlasSprite.class || !MetalGeometry.enabled()
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return;
        if (homelab$tiles == null) homelab$tiles = new FluidTiles();
        int[] tile = homelab$tiles.local(face,a,b,c,d,depth,sprite,scale);
        if (tile == null) return;
        var pose = stack.last();
        if (MetalGeometry.fluid(consumer,pose.pose(),tile,light,ColorARGB.toABGR(argb),
                homelab$tiles.packedNormal(pose, face))) ci.cancel();
    }
}
