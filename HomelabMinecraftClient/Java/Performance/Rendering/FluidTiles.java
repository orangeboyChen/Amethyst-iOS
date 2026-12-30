package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import net.createmod.catnip.render.FluidRenderHelper;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// Catnip splits faces at integer tile boundaries. Capture its exact local
// coordinates and shrunken UVs. The live pose, tint, light and normals never
// enter the key. A new atlas supplies new sprite identities.
public final class FluidTiles implements VertexConsumer {
    private final Entry[] entries = new Entry[16];
    private int next;
    private final int[] scratch = new int[16*5];
    private int size;
    private final PoseStack identity = new PoseStack();
    private final Vector3f normal = new Vector3f();

    private record Entry(WeakReference<TextureAtlasSprite> sprite, Direction face,
                         float a, float b, float c, float d, float depth, float scale, int[] data) {}

    public int[] local(Direction face, float a, float b, float c, float d, float depth,
                       TextureAtlasSprite sprite, float scale) {
        // At most four quads. Avoid large or degenerate modded faces.
        if (!(a >= -1 && b >= -1 && a < c && b < d && c <= 1 && d <= 1
                && Float.isFinite(depth) && (scale == .5f || scale == 1f))) return null;
        for (int n=0; n<entries.length; ++n) {
            Entry e = entries[(next-1-n)&15];
            if (e == null) break;
            if (e.face == face && e.a == a && e.b == b && e.c == c && e.d == d
                    && e.depth == depth && e.scale == scale && e.sprite.get() == sprite) return e.data;
        }
        size = 0;
        FluidRenderHelper.renderTiledFace(face,a,b,c,d,depth,this,identity,0,-1,sprite,scale);
        if (size < 20 || size > scratch.length || size % 20 != 0) return null;
        int[] data = Arrays.copyOf(scratch, size);
        entries[next] = new Entry(new WeakReference<>(sprite),face,a,b,c,d,depth,scale,data);
        next = (next+1)&15;
        return data;
    }

    public int packedNormal(PoseStack.Pose pose, Direction face) {
        pose.transformNormal(face.getStepX(),face.getStepY(),face.getStepZ(),normal);
        return pack(normal.x) | (pack(normal.y)<<8) | (pack(normal.z)<<16);
    }

    private static int pack(float x) { return ((int)(Math.max(-1f, Math.min(1f,x))*127f)) & 255; }

    @Override public VertexConsumer addVertex(Matrix4f m,float x,float y,float z) { return addVertex(x,y,z); }
    @Override public VertexConsumer addVertex(float x,float y,float z) {
        if (size < scratch.length) {
            scratch[size] = Float.floatToRawIntBits(x);
            scratch[size+1] = Float.floatToRawIntBits(y);
            scratch[size+2] = Float.floatToRawIntBits(z);
        }
        size += 5;
        return this;
    }
    @Override public VertexConsumer setUv(float u,float v) {
        if (size <= scratch.length) {
            scratch[size-2] = Float.floatToRawIntBits(u);
            scratch[size-1] = Float.floatToRawIntBits(v);
        }
        return this;
    }
    @Override public VertexConsumer setColor(int r,int g,int b,int a) { return this; }
    @Override public VertexConsumer setUv1(int u,int v) { return this; }
    @Override public VertexConsumer setUv2(int u,int v) { return this; }
    @Override public VertexConsumer setNormal(float x,float y,float z) { return this; }
}
