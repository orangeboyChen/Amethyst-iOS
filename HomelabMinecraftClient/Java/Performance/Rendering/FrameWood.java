package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.*;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

// Keep the wood only. Map pixels, decorations, held items and labels
// continue to use Minecraft's original renderers.
public final class FrameWood {
    private record Geometry(int[] data, TextureAtlasSprite[] sprites) {}
    private final IdentityHashMap<BakedModel,Geometry> models = new IdentityHashMap<>();
    private final Tesselator builder = new Tesselator(4096);
    private static final boolean trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private int draws;

    private Geometry capture(ModelBlockRenderer renderer, BakedModel model) {
        var sprites = new LinkedHashSet<TextureAtlasSprite>();
        var random = RandomSource.create(42L);
        for (int i=0; i<7; i++) {
            random.setSeed(42L);
            for (var quad : model.getQuads(null,i == 6 ? null : Direction.from3DDataValue(i),random))
                if (quad.getSprite() != null) sprites.add(quad.getSprite());
        }
        var writer = builder.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        renderer.renderModel(new PoseStack().last(),writer,null,model,1,1,1,0,0);
        try (var mesh = writer.build()) {
            if (mesh == null) return null;
            var src = mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            if (src.remaining() < 144 || src.remaining() > 36*1024 || src.remaining()%144 != 0) return null;
            int[] data = new int[src.remaining()/4];
            src.asIntBuffer().get(data);
            for (int i=0; i<data.length; i+=9) {
                // The regular cube path supplies tint, overlay and light
                // per draw. Preserve custom colored or emissive models.
                if (data[i+3] != -1 || data[i+6] != 0 || data[i+7] != 0) return null;
            }
            return new Geometry(data,sprites.toArray(TextureAtlasSprite[]::new));
        }
    }

    public boolean draw(ModelBlockRenderer renderer, PoseStack.Pose pose, VertexConsumer consumer,
                        BakedModel model, int light, int overlay, boolean trusted) {
        Geometry geometry = models.get(model);
        if (geometry == null) {
            if (models.containsKey(model)) return false;
            if (models.size() >= 4) models.clear();
            geometry = capture(renderer,model);
            models.put(model,geometry);
        }
        if (geometry == null || !MetalGeometry.cube(consumer,pose,null,geometry.data,light,overlay,-1,trusted))
            return false;
        for (var sprite : geometry.sprites) SpriteUtil.INSTANCE.markSpriteActive(sprite);
        if (trace && (++draws == 1 || draws%1000 == 0))
            System.err.println("[Frames] cached draws=" + draws + " vertices=" + geometry.data.length/9);
        return true;
    }
}
