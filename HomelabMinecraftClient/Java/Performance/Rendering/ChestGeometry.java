package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.model.geom.ModelPart;

// Local model data only. Sprite UV remapping, transforms and packed light
// are supplied separately by the renderer on every draw.
public record ChestGeometry(Part lid, Part lock, Part bottom, int[] vertices) {
    public record Part(ModelPart.Cube cube, float x, float y, float z) {
        public Part(ModelPart part, ModelPart.Cube cube) {
            this(cube, part.x, part.y, part.z);
        }
        public boolean matches(ModelPart part, ModelPart.Cube current) {
            return cube == current && x == part.x && y == part.y && z == part.z;
        }
    }

    public static boolean closed(ModelPart part) {
        return part.visible && !part.skipDraw && part.xRot == 0 && part.yRot == 0 && part.zRot == 0
            && part.xScale == 1 && part.yScale == 1 && part.zScale == 1;
    }

    // A private sink records only complete, unmodified local vertices.
    // Avoid re-entering the GPU batcher to build its own input template.
    public static int[] capture(ModelPart lid, ModelPart lock, ModelPart bottom) {
        var sink = new Capture();
        var pose = new PoseStack();
        lid.render(pose, sink, 0, 0);
        lock.render(pose, sink, 0, 0);
        bottom.render(pose, sink, 0, 0);
        return sink.invalid ? null : unpack(sink.data.flip());
    }

    private static final class Capture implements VertexConsumer {
        final ByteBuffer data = ByteBuffer.allocate(72 * 36).order(ByteOrder.nativeOrder());
        boolean invalid;

        @Override public void addVertex(float x, float y, float z, int color, float u, float v,
                                        int overlay, int light, float nx, float ny, float nz) {
            if (data.remaining() < 36) { invalid = true; return; }
            data.putFloat(x).putFloat(y).putFloat(z).putInt(color).putFloat(u).putFloat(v);
            data.putInt(overlay).putInt(light).put((byte)(nx*127)).put((byte)(ny*127)).put((byte)(nz*127)).put((byte)0);
        }

        // Mod-supplied partial vertex formats require the original draw.
        public VertexConsumer addVertex(float x, float y, float z) { invalid = true; return this; }
        public VertexConsumer setColor(int r, int g, int b, int a) { invalid = true; return this; }
        public VertexConsumer setUv(float u, float v) { invalid = true; return this; }
        public VertexConsumer setUv1(int x, int y) { invalid = true; return this; }
        public VertexConsumer setUv2(int x, int y) { invalid = true; return this; }
        public VertexConsumer setNormal(float x, float y, float z) { invalid = true; return this; }
    }

    public static int[] unpack(ByteBuffer bytes) {
        // One complete six-faced cuboid per part in NEW_ENTITY format.
        if (bytes.remaining() != 3 * 24 * 36) return null;
        int[] words = new int[3 * 24 * 9];
        bytes.duplicate().order(ByteOrder.nativeOrder()).asIntBuffer().get(words);
        for (int i = 0; i < words.length; i += 9) {
            // Never flatten a material override or emissive vertex into
            // the single light and overlay shared by a vanilla chest.
            if (words[i+3] != -1 || words[i+6] != 0 || words[i+7] != 0) return null;
            int normal = words[i+8] & 0xffffff;
            if (normal != 127 && normal != 129 && normal != (127 << 8) && normal != (129 << 8)
                    && normal != (127 << 16) && normal != (129 << 16)) return null;
        }
        return words;
    }
}
