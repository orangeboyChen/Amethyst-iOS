package com.nowcent.homelab.minecraftclient.performance;

import java.util.LinkedHashSet;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.client.model.quad.BakedQuadView;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

// One vanilla baked model in one open geometry buffer. The immutable
// faces use Sodium's 32 words plus its face normal and untinted color.
// No model, sprite or buffer offset survives the end of this batch.
final class SimpleItemMesh {
    private static final Direction[] sides = Direction.values();
    private static final RandomSource random = RandomSource.create(42L);
    final int start, faces;
    final TextureAtlasSprite[] sprites;

    private SimpleItemMesh(int start, int faces, TextureAtlasSprite[] sprites) {
        this.start = start;
        this.faces = faces;
        this.sprites = sprites;
    }

    // Writes only to the uncommitted tail. A failed capture neither
    // reserves vertices nor changes the batch's high-water mark.
    static SimpleItemMesh capture(SimpleBakedModel model, int[] data, int start) {
        int at = start;
        var sprites = new LinkedHashSet<TextureAtlasSprite>();
        for (int side=0; side<=sides.length; ++side) {
            random.setSeed(42L);
            var list = model.getQuads(null, side==sides.length ? null : sides[side], random);
            int n = list.size();
            if (n > (data.length-at)/34 || n > 512-(at-start)/34) return null;
            for (int i=0; i<n; ++i) {
                var quad = list.get(i);
                if (quad.getClass()!=BakedQuad.class || !(quad instanceof BakedQuadView view)
                        || view.hasColor() || quad.getVertices().length!=32) return null;
                System.arraycopy(quad.getVertices(),0,data,at,32);
                data[at+32] = view.getFaceNormal();
                data[at+33] = -1;
                at += 34;
                if (quad.getSprite()!=null) sprites.add(quad.getSprite());
            }
        }
        if (at==start) return null;
        return new SimpleItemMesh(start, (at-start)/34, sprites.toArray(TextureAtlasSprite[]::new));
    }

    void mark() {
        for (var sprite : sprites) SpriteUtil.INSTANCE.markSpriteActive(sprite);
    }
}
