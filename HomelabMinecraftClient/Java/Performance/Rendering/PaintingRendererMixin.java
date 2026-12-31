package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.PaintingTiles;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.util.IdentityHashMap;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.PaintingRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.entity.decoration.Painting;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PaintingRenderer.class, remap = false)
abstract class PaintingRendererMixin {
    @Unique private final IdentityHashMap<TextureAtlasSprite, PaintingTiles> homelab$tiles = new IdentityHashMap<>();
    @Unique private TextureAtlasSprite homelab$back;
    @Unique private Tesselator homelab$builder;
    @Unique private boolean homelab$capturing;

    @Shadow private void renderPainting(PoseStack stack, VertexConsumer consumer, Painting painting,
            int width, int height, TextureAtlasSprite front, TextureAtlasSprite back) { throw new AssertionError(); }

    @Shadow private void vertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float y,
            float u, float v, float z, int nx, int ny, int nz, int light) { throw new AssertionError(); }

    @Unique
    private PaintingTiles homelab$capture(Painting painting, int width, int height,
                                           TextureAtlasSprite front, TextureAtlasSprite back) {
        homelab$capturing = true;
        try {
            if (homelab$builder == null) homelab$builder = new Tesselator(4096);
            var buffer = homelab$builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            renderPainting(new PoseStack(), buffer, painting, width, height, front, back);
            try (MeshData mesh = buffer.build()) {
                return mesh == null ? null : PaintingTiles.capture(width, height, mesh.vertexBuffer());
            }
        } finally {
            homelab$capturing = false;
        }
    }

    @Inject(method = "renderPainting", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$paint(PoseStack stack, VertexConsumer consumer, Painting painting,
                               int width, int height, TextureAtlasSprite front, TextureAtlasSprite back,
                               CallbackInfo ci) {
        if (homelab$capturing || !MetalGeometry.enabled() || !RenderSystem.isOnRenderThread()
                || consumer.getClass() != BufferBuilder.class || getClass() != (Class<?>)PaintingRenderer.class
                || painting.getClass() != Painting.class || front.getClass() != TextureAtlasSprite.class
                || back.getClass() != TextureAtlasSprite.class || ShadersModHelper.isShaderPackInUse()
                || width <= 0 || width > 16 || height <= 0 || height > 16) return;
        // Sprite identities change on atlas reload. Bound custom pack memory too.
        if (back != homelab$back || homelab$tiles.size() >= 64) {
            homelab$tiles.clear();
            homelab$back = back;
        }
        PaintingTiles tiles = homelab$tiles.get(front);
        boolean fresh = tiles == null || tiles.width() != width || tiles.height() != height;
        if (fresh) {
            tiles = homelab$capture(painting, width, height, front, back);
            if (tiles == null) return;
            homelab$tiles.put(front, tiles);
        }
        var pose = stack.last();
        boolean trusted = ((PoseAccess)(Object)pose).homelab$trustedNormals();
        for (int i = 0; i < tiles.vertices().length; i++) {
            int[] tile = tiles.vertices()[i];
            // The capture already queried this frame's light. Never reuse it on later frames.
            int light = fresh ? tile[7] : LevelRenderer.getLightColor(painting.level(),
                tiles.lightPosition(i, painting.getDirection(), painting.getX(), painting.getY(),
                    painting.getZ(), painting.getBlockX(), painting.getBlockZ()));
            if (MetalGeometry.cube(consumer, pose, null, tile, light, OverlayTexture.NO_OVERLAY, -1, trusted))
                continue;
            // Capacity can run out mid-painting. Replay only the missing tile.
            for (int j = 0; j < tile.length; j += 9) {
                int normal = tile[j+8];
                vertex(pose, consumer, Float.intBitsToFloat(tile[j]), Float.intBitsToFloat(tile[j+1]),
                    Float.intBitsToFloat(tile[j+4]), Float.intBitsToFloat(tile[j+5]), Float.intBitsToFloat(tile[j+2]),
                    (byte)normal / 127, (byte)(normal >> 8) / 127, (byte)(normal >> 16) / 127, light);
            }
        }
        ci.cancel();
    }
}
