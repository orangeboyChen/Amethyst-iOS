package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.caffeinemc.mods.sodium.client.model.quad.BakedQuadView;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.resources.model.SimpleBakedModel;

// Render-thread buffers only. A single compute pass fills every reserved
// range before the completed mesh is available to sorting or ANGLE upload.
public final class MetalGeometry {
    public interface Sink {
        MetalGeometry homelab$batch(VertexFormat expected);
        int homelab$reserve(int count, boolean promote);
    }

    private static final MethodHandle submit = lookup();
    private static final MethodHandle retain = templateBridge();

    private static MethodHandle templateBridge() {
        if (submit == null) return null;
        try {
            var bridge = ClassLoader.getSystemClassLoader().loadClass("MeshBatch");
            return MethodHandles.publicLookup().findStatic(bridge, "retainTemplate",
                MethodType.methodType(int.class, int[].class));
        } catch (ReflectiveOperationException unavailable) { return null; }
    }

    // Only called on first use or template replacement. A zero result
    // leaves the draw on the ordinary per-batch upload path.
    public static Integer retainTemplate(int[] vertices) {
        if (retain == null) return null;
        try {
            int token = (int)retain.invokeExact(vertices);
            return token < 0 ? Integer.valueOf(token) : null;
        } catch (RuntimeException | Error e) { throw e; }
        catch (Throwable e) { throw new IllegalStateException("Template upload failed", e); }
    }

    private static final ArrayDeque<MetalGeometry> pool = new ArrayDeque<>();
    // A busy machine layer can exceed the small pool on every frame. Keep
    // up to two large scratch sets without letting all twelve grow to that size.
    private static int largeInPool;
    private boolean large() { return jobs.length + data.length + states.length > 65536; }
    private int[] jobs = new int[64], data = new int[512];
    private float[] states = new float[256];
    private int count, words, floats, queued;
    private java.util.IdentityHashMap<int[],Integer> templates;
    // Only adjacent reservations with identical templates, layouts and axes
    // can share one command header. Other writers may interleave at any time.
    private int[] runTemplate;
    private int runHead, runEnd, runNext, runLength, runFlags;
    private static int copies, repeats, joined;
    private ByteBuffer immediate;
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static boolean loggedTint, loggedDouble;

    private static MethodHandle lookup() {
        if (!MetalOutput.TERRAIN || Boolean.getBoolean("homelab.disableMetalGeometry")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("MeshBatch");
            return MethodHandles.publicLookup().findStatic(bridge, "geometry",
                MethodType.methodType(boolean.class, int[].class, int.class, float[].class, int.class,
                                      int[].class, int.class, ByteBuffer.class));
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    public static MetalGeometry acquire() {
        if (pool.isEmpty()) return new MetalGeometry();
        MetalGeometry batch = pool.pop();
        if (batch.large()) largeInPool--;
        return batch;
    }

    private static MetalGeometry get(VertexConsumer consumer, VertexFormat format, int stride) {
        if (submit == null || consumer.getClass() != BufferBuilder.class || format.getVertexSize() != stride
                || !RenderSystem.isOnRenderThread()) return null;
        return ((Sink)consumer).homelab$batch(format);
    }

    private boolean add(VertexConsumer consumer, int kind, int vertices, int stateSize, int dataSize,
                        int light, int attribute, int flags) {
        if (count >= 4096 || floats + stateSize > 262144 || words + dataSize > 1048576) return false;
        if (count*8 == jobs.length) jobs = Arrays.copyOf(jobs, jobs.length*2);
        if (floats + stateSize > states.length) states = Arrays.copyOf(states, states.length*2);
        if (words + dataSize > data.length)
            data = Arrays.copyOf(data, Math.max(data.length*2, words + dataSize));
        int j = count++ * 8;
        jobs[j] = kind;
        int threshold = SharedGeometryStorage.VERTICES;
        jobs[j+1] = consumer == null ? 0 : ((Sink)consumer).homelab$reserve(vertices,
            queued < threshold && queued + vertices >= threshold);
        queued += vertices;
        jobs[j+2] = vertices;
        jobs[j+3] = floats;
        jobs[j+4] = words;
        jobs[j+5] = light;
        jobs[j+6] = attribute;
        jobs[j+7] = flags;
        floats += stateSize;
        words += dataSize;
        return true;
    }

    // Prefer a resident Catnip mesh. Uncached templates use the open batch.
    // Draw order, output ranges, parent poses and lighting stay independent.
    public static boolean instance(VertexConsumer consumer, int[] vertices, Integer resident, float[] state, int light,
                                   int axis, float time, float speed, float offset) {
        if (DefaultVertexFormat.NEW_ENTITY.getVertexSize() != 36 || DefaultVertexFormat.BLOCK.getVertexSize() != 32
                || axis < 0 || axis > 2 || !(offset >= -Float.MAX_VALUE && offset <= Float.MAX_VALUE)) return false;
        // A finite product also excludes NaN and infinity in either input.
        float rotation = time * speed * 3f;
        if (!(rotation >= -Float.MAX_VALUE && rotation <= Float.MAX_VALUE)) return false;
        Sink sink = (Sink)consumer;
        MetalGeometry batch = sink.homelab$batch(DefaultVertexFormat.NEW_ENTITY);
        int stride = 36;
        if (batch == null) {
            batch = sink.homelab$batch(DefaultVertexFormat.BLOCK);
            if (batch == null) return false;
            stride = 32;
        }
        int length = 37 + (int)state[36];
        int flags = stride | ((9+axis)<<7);
        int n = vertices.length/9;
        boolean runs = ClientRenderOptions.machineRuns;
        if (runs && batch.runTemplate == vertices && batch.runNext == batch.count
                && batch.runLength == length && batch.runFlags == flags
                && batch.count < 4096 && batch.floats + length + 3 <= batch.states.length
                && batch.count*8 < batch.jobs.length && batch.floats + length + 3 <= 262144) {
            int threshold = SharedGeometryStorage.VERTICES;
            int offsetBytes = sink.homelab$reserve(n, batch.queued < threshold && batch.queued + n >= threshold);
            int j = batch.count++ * 8;
            batch.queued += n;
            batch.jobs[j+5] = light;
            if (offsetBytes == batch.runEnd) {
                // The header stores the number of additional instances.
                // Each child still owns its live transform, phase and light.
                batch.jobs[batch.runHead+7] += 1 << 16;
                if (profile && ++joined % 10000 == 0)
                    System.err.println("[Create] joined=" + joined);
            } else {
                // A vanilla write can advance the same buffer without a job.
                System.arraycopy(batch.jobs, batch.runHead, batch.jobs, j, 5);
                batch.jobs[j+1] = offsetBytes;
                batch.jobs[j+3] = batch.floats;
                batch.jobs[j+6] = -1;
                batch.jobs[j+7] = flags;
                batch.runHead = j;
            }
            batch.floats += length+3;
            batch.runEnd = offsetBytes + stride*n;
            batch.runNext = batch.count;
        } else {
            Integer saved = resident;
            if (saved == null) {
                if (batch.templates == null) batch.templates = new java.util.IdentityHashMap<>(8);
                saved = batch.templates.get(vertices);
            }
            if (!batch.add(consumer, 0, n, length+3, saved == null ? vertices.length : 0,
                           light, -1, flags)) return false;
            int j = (batch.count-1)*8;
            if (saved == null) {
                int start = batch.words - vertices.length;
                System.arraycopy(vertices, 0, batch.data, start, vertices.length);
                batch.templates.put(vertices, start);
                if (profile) copies++;
            } else {
                batch.jobs[j+4] = saved;
                if (profile && ++repeats % 25000 == 0)
                    System.err.println("[Create] instances=" + repeats + " template copies=" + copies);
            }
            if (runs) {
                batch.runTemplate = vertices;
                batch.runHead = j;
                batch.runEnd = batch.jobs[j+1] + stride*n;
                batch.runLength = length;
                batch.runFlags = flags;
                batch.runNext = batch.count;
            }
        }
        System.arraycopy(state, 0, batch.states, batch.floats-length-3, length);
        batch.states[batch.floats-3] = time;
        batch.states[batch.floats-2] = speed;
        batch.states[batch.floats-1] = offset;
        return true;
    }

    public static boolean machine(VertexConsumer consumer, VertexFormat format, int[] vertices,
                                  float[] state, int light, int overlay) {
        return machine(consumer, format, vertices, state, light, overlay, null, null, 0);
    }

    // Bit 6 appends the six live scrolling-UV parameters after the variable
    // shade boundary list. Never retain a reference to a mutable belt sprite.
    public static boolean machine(VertexConsumer consumer, VertexFormat format, int[] vertices,
                                  float[] state, int light, int overlay, float[] scroll,
                                  PoseStack.Pose local, int mode) {
        return machine(consumer, format, vertices, state, light, overlay, scroll, local, mode, 0);
    }

    public static boolean machine(VertexConsumer consumer, VertexFormat format, int[] vertices,
                                  float[] state, int light, int overlay, float[] scroll,
                                  PoseStack.Pose local, int mode, float angle) {
        int stride = format.getVertexSize();
        if ((stride != 32 && stride != 36) || (scroll != null && scroll.length != 6)) return false;
        MetalGeometry batch = get(consumer, format, stride);
        int size = 37 + (int)state[36];
        int extra = scroll == null ? 0 : 6;
        int length = size + extra + (mode >= 5 ? 1 : local == null ? 0 : 25);
        int flags = stride | (scroll == null ? 0 : 64) | (mode << 7);
        if (batch == null || !batch.add(consumer, 0, vertices.length/9, length, vertices.length,
                                        light, overlay, flags)) return false;
        System.arraycopy(vertices, 0, batch.data, batch.words-vertices.length, vertices.length);
        int base = batch.floats-length;
        System.arraycopy(state, 0, batch.states, base, size);
        if (scroll != null) System.arraycopy(scroll, 0, batch.states, base+size, extra);
        if (mode >= 5) batch.states[batch.floats-1] = angle;
        else if (local != null) {
            local.pose().get(batch.states, batch.floats-25);
            local.normal().get(batch.states, batch.floats-9);
        }
        return true;
    }

    private static int plainDraws;

    private java.util.IdentityHashMap<SimpleBakedModel,SimpleItemMesh> items;
    private static int modelHits;

    public static boolean simpleItem(SimpleBakedModel model, VertexConsumer writer, PoseStack.Pose pose,
                                     int light, int overlay, boolean multiply, boolean trusted) {
        MetalGeometry batch = get(writer, DefaultVertexFormat.NEW_ENTITY, 36);
        if (batch == null || batch.count >= 4096 || batch.floats + 25 > 262144) return false;
        if (batch.items == null) batch.items = new java.util.IdentityHashMap<>(4);
        var mesh = batch.items.get(model);
        if (mesh == null) {
            if (batch.items.size() >= 32 || batch.items.containsKey(model)) return false;
            // The first model may have more than the initial 512 words.
            int space = Math.min(1048576,batch.words+34*128);
            if (batch.data.length < space)
                batch.data = Arrays.copyOf(batch.data,Math.max(batch.data.length*2,space));
            mesh = SimpleItemMesh.capture(model, batch.data, batch.words);
            batch.items.put(model,mesh);
            if (mesh == null) return false;
            batch.words += mesh.faces*34;
        } else if (profile && ++modelHits % 5000 == 0) {
            System.err.println("[GeoTrace] repeated item models=" + modelHits);
        }
        if (!batch.add(writer,1,mesh.faces*4,25,0,light,overlay,(multiply ? 1 : 0) | (trusted ? 2 : 0)))
            return false;
        batch.jobs[(batch.count-1)*8+4] = mesh.start;
        pose.pose().get(batch.states,batch.floats-25);
        pose.normal().get(batch.states,batch.floats-9);
        mesh.mark();
        return true;
    }

    // Untinted faces can be staged directly into the unused batch tail.
    // No tint callbacks or writer calls until all faces are valid. A failed
    // probe leaves words/count unchanged so the original path owns the draw.
    public static boolean plainItems(VertexBufferWriter writer, PoseStack.Pose pose, List<BakedQuad> quads,
                                     int light, int overlay, boolean multiply, boolean trusted) {
        int n = quads.size();
        if (n < 1 || n > 512 || ((Object)writer).getClass() != BufferBuilder.class
                || quads.getClass() != java.util.ArrayList.class)
            return false;
        VertexConsumer consumer = (VertexConsumer)writer;
        MetalGeometry batch = get(consumer, DefaultVertexFormat.NEW_ENTITY, 36);
        if (batch == null) return false;
        int end = batch.words + n*34;
        if (end > 1048576) return false;
        if (end > batch.data.length) batch.data = Arrays.copyOf(batch.data, Math.max(end, batch.data.length*2));
        int[] data = batch.data;
        int offset = batch.words;
        for (int i = 0; i < n; i++, offset += 34) {
            BakedQuad quad = quads.get(i);
            if (quad.getClass() != BakedQuad.class || !(quad instanceof BakedQuadView view) || view.hasColor())
                return false;
            int[] vertices = quad.getVertices();
            if (vertices.length != 32) return false;
            System.arraycopy(vertices, 0, data, offset, 32);
            data[offset+32] = view.getFaceNormal();
            data[offset+33] = -1;
        }
        if (!batch.add(consumer, 1, n*4, 25, n*34, light, overlay,
                       (multiply ? 1 : 0) | (trusted ? 2 : 0))) return false;
        pose.pose().get(batch.states, batch.floats-25);
        pose.normal().get(batch.states, batch.floats-9);
        for (int i = 0; i < n; i++) {
            TextureAtlasSprite sprite = quads.get(i).getSprite();
            if (sprite != null) SpriteUtil.INSTANCE.markSpriteActive(sprite);
        }
        if (profile && ++plainDraws % 5000 == 0) System.err.println("[GeoTrace] plain items=" + plainDraws);
        return true;
    }

    public static boolean items(VertexBufferWriter writer, PoseStack.Pose pose, List<BakedQuad> quads,
                                ItemColors colors, ItemStack stack, int light, int overlay,
                                boolean multiply, boolean trusted) {
        int n = quads.size();
        if (n < 1 || n > 4096 || !RenderSystem.isOnRenderThread()) return false;
        // Sodium has already validated the writer and format. Glint uses a
        // double writer that needs to copy the transformed data to both targets.
        boolean dual = writer.getClass().getName().equals("com.mojang.blaze3d.vertex.VertexMultiConsumer$Double");
        if (dual && (n > 512 || MemoryStack.stackGet().getPointer() < 8192)) return false;
        if (!dual && !((Object)writer instanceof BufferBuilder)) return false;
        VertexConsumer consumer = dual ? null : (VertexConsumer)writer;
        MetalGeometry batch = dual ? acquire() : get(consumer, DefaultVertexFormat.NEW_ENTITY, 36);
        if (batch == null) return false;
        // Resolve the mod's live per-face tint before reserving storage. An
        // item color provider may itself invoke the renderer.
        int[] tints = null;
        for (int i = 0; i < n; i++) {
            var view = (BakedQuadView)quads.get(i);
            if (!view.hasColor()) continue;
            if (tints == null) {
                tints = new int[n];
                Arrays.fill(tints, -1);
            }
            tints[i] = ColorARGB.toABGR(colors.getColor(stack, view.getColorIndex()));
        }
        if (!batch.add(consumer, 1, n*4, 25, n*34, light, overlay,
                       (multiply ? 1 : 0) | (trusted ? 2 : 0))) return false;
        pose.pose().get(batch.states, batch.floats-25);
        pose.normal().get(batch.states, batch.floats-9);
        int offset = batch.words - n*34;
        for (int i = 0; i < n; i++, offset += 34) {
            BakedQuad quad = quads.get(i);
            System.arraycopy(quad.getVertices(), 0, batch.data, offset, 32);
            batch.data[offset+32] = ((BakedQuadView)quad).getFaceNormal();
            batch.data[offset+33] = tints == null ? -1 : tints[i];
        }
        if (dual) batch.pushDouble(writer, n);
        if (profile && ((!loggedTint && tints != null) || (!loggedDouble && dual))) {
            loggedTint |= tints != null;
            loggedDouble |= dual;
            System.err.println("[ItemBatch] tint=" + (tints != null) + " dual=" + dual + " faces=" + n);
        }
        return true;
    }

    private void pushDouble(VertexBufferWriter writer, int faces) {
        int bytes = faces*144;
        if (immediate == null || immediate.capacity() < bytes)
            immediate = ByteBuffer.allocateDirect(Math.max(4096, bytes));
        assemble(immediate);
        // Sodium allocates two copies on its MemoryStack. Bound their
        // lifetime to at most eight quads per push, even on intricate models.
        long base = MemoryUtil.memAddress(immediate);
        for (int i = 0; i < faces; i += 8) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                writer.push(stack, base + i*144L, Math.min(8, faces-i)*4, DefaultVertexFormat.NEW_ENTITY);
            }
        }
        recycle();
    }

    public static boolean enabled() { return submit != null; }

    private static int groups, groupedParts, reusedRigs, copiedRigs;

    // Reserve a single continuous range. The native reader expands this
    // descriptor in place before dispatching the ordinary CPU/Metal jobs.
    public static boolean body(VertexConsumer consumer, PoseStack.Pose pose, List<ModelPart> pieces,
                               int[][] meshes, int first, int end, int light, int overlay, int color,
                               boolean trusted) {
        return packBody(consumer, pose, pieces, null, meshes, first, end, (end-first)*216, null, null,
            light, overlay, color, trusted);
    }

    public static boolean rig(VertexConsumer consumer, PoseStack.Pose pose, ModelPart[] rig,
                              int[][] meshes, int n, int words, int[] template, Integer resident, int light, int overlay, int color, boolean trusted) {
        return packBody(consumer, pose, null, rig, meshes, 0, n, words, template, resident, light, overlay, color, trusted);
    }

    private static boolean packBody(VertexConsumer consumer, PoseStack.Pose pose, List<ModelPart> pieces,
                                    ModelPart[] rig, int[][] meshes, int first, int end, int words, int[] template, Integer resident,
                                    int light, int overlay, int color, boolean trusted) {
        int n = end - first;
        MetalGeometry batch = get(consumer, DefaultVertexFormat.NEW_ENTITY, 36);
        if (batch == null || n < 2 || n > 16 || batch.count > 4096-n
                || batch.floats > 262144-n*36) return false;
        // Each animal has its own output and state span. Only the immutable
        // local cube data can alias within or across batches.
        if (template != null && template.length != words) return false;
        Integer saved = resident;
        if (template != null && saved == null) {
            if (batch.templates == null) batch.templates = new java.util.IdentityHashMap<>(8);
            saved = batch.templates.get(template);
        }
        if (saved == null && batch.words > 1048576-words) return false;
        if (batch.jobs.length < (batch.count+n)*8)
            batch.jobs = Arrays.copyOf(batch.jobs, Math.max(batch.jobs.length*2, (batch.count+n)*8));
        if (batch.states.length < batch.floats + n*36)
            batch.states = Arrays.copyOf(batch.states, Math.max(batch.states.length*2, batch.floats+n*36));
        int base = batch.floats, offset = batch.words;
        if (!batch.add(consumer,3,words/9,36*n,saved == null ? words : 0,light,overlay,color)) return false;
        if (saved != null) {
            batch.jobs[(batch.count-1)*8+4] = saved;
            if (profile) reusedRigs++;
        } else if (template != null) {
            System.arraycopy(template,0,batch.data,offset,words);
            batch.templates.put(template,offset);
            if (profile) copiedRigs++;
        }
        batch.count += n-1;
        float[] s = batch.states;
        pose.pose().get(s,base);
        pose.normal().get(s,base+16);
        s[base+25] = s[base+26] = 0;
        s[base+27] = s[base+28] = 1;
        boolean compound = words != n*216;
        s[base+29] = (trusted ? 5 : 4) + (compound ? 2 : 0);
        if (compound) s[base+26] = n;
        for (int i=first; i<end; i++, base+=36) {
            ModelPart part = rig == null ? pieces.get(i) : rig[i];
            if (compound) s[base+25] = meshes[i].length / 216;
            if (template == null) {
                int length = meshes[i].length;
                System.arraycopy(meshes[i],0,batch.data,offset,length);
                offset += length;
            }
            s[base+30] = part.x*.0625f;
            s[base+31] = part.y*.0625f;
            s[base+32] = part.z*.0625f;
            s[base+33] = part.xRot;
            s[base+34] = part.yRot;
            s[base+35] = part.zRot;
        }
        if (profile) {
            groupedParts += n;
            if (++groups % 10000 == 0)
                System.err.println("[Geometry] animal groups=" + groups + " parts=" + groupedParts
                    + " shared=" + reusedRigs + " staged=" + copiedRigs);
        }
        return true;
    }

    public static boolean part(VertexConsumer consumer, PoseStack.Pose pose, int[] local,
                               int light, int overlay, int color, boolean trusted,
                               float x, float y, float z, float rx, float ry, float rz) {
        MetalGeometry batch = get(consumer, DefaultVertexFormat.NEW_ENTITY, 36);
        if (batch == null || !batch.add(consumer, 3, local.length/9, 36, local.length,
                                        light, overlay, color)) return false;
        System.arraycopy(local, 0, batch.data, batch.words-local.length, local.length);
        float[] s = batch.states;
        int i = batch.floats - 36;
        pose.pose().get(s, i);
        pose.normal().get(s, i+16);
        s[i+25] = s[i+26] = 0;
        s[i+27] = s[i+28] = 1;
        s[i+29] = trusted ? 3 : 2;
        s[i+30] = x; s[i+31] = y; s[i+32] = z;
        s[i+33] = rx; s[i+34] = ry; s[i+35] = rz;
        return true;
    }

    public static boolean cube(VertexConsumer consumer, PoseStack.Pose pose, TextureAtlasSprite sprite,
                               int[] local, int light, int overlay, int color, boolean trusted) {
        MetalGeometry batch = get(consumer, DefaultVertexFormat.NEW_ENTITY, 36);
        if (batch == null || !batch.add(consumer, 3, local.length/9, 30, local.length,
                                        light, overlay, color)) return false;
        System.arraycopy(local, 0, batch.data, batch.words-local.length, local.length);
        float[] s = batch.states;
        int i = batch.floats - 30;
        pose.pose().get(s, i);
        pose.normal().get(s, i+16);
        s[i+25] = sprite == null ? 0 : sprite.getU0();
        s[i+26] = sprite == null ? 0 : sprite.getV0();
        s[i+27] = sprite == null ? 1 : sprite.getU1() - s[i+25];
        s[i+28] = sprite == null ? 1 : sprite.getV1() - s[i+26];
        s[i+29] = trusted ? 1 : 0;
        return true;
    }

    public static boolean fluid(VertexConsumer consumer, Matrix4f matrix, int[] tile,
                                int light, int abgr, int normal) {
        MetalGeometry batch = get(consumer, DefaultVertexFormat.BLOCK, 32);
        if (batch == null || !batch.add(consumer, 4, tile.length/5, 16, tile.length, light, abgr, normal))
            return false;
        System.arraycopy(tile, 0, batch.data, batch.words-tile.length, tile.length);
        matrix.get(batch.states, batch.floats-16);
        return true;
    }

    public static boolean glyph(VertexConsumer consumer, Matrix4f matrix, float left, float right,
                                float top, float bottom, float topShear, float bottomShear,
                                float u0, float u1, float v0, float v1, int color, int light) {
        MetalGeometry batch = get(consumer, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, 28);
        if (batch == null || !batch.add(consumer, 2, 4, 26, 0, light, color, 0)) return false;
        float[] s = batch.states;
        int i = batch.floats - 26;
        matrix.get(s, i);
        s[i+16] = left; s[i+17] = right; s[i+18] = top; s[i+19] = bottom;
        s[i+20] = topShear; s[i+21] = bottomShear;
        s[i+22] = u0; s[i+23] = u1; s[i+24] = v0; s[i+25] = v1;
        return true;
    }

    public void finish(MeshData mesh) {
        if (count != 0) assemble(mesh.vertexBuffer());
        recycle();
    }

    private void assemble(ByteBuffer target) {
        try {
            if (!(boolean)submit.invokeExact(jobs, count, states, floats, data, words, target)) throw new IllegalStateException("Invalid geometry ranges");
        } catch (Throwable error) {
            throw new IllegalStateException("Mesh assembly failed", error);
        }
    }

    private void recycle() {
        if (templates != null && !templates.isEmpty()) templates.clear();
        if (items != null && !items.isEmpty()) items.clear();
        runTemplate = null;
        count = words = floats = queued = 0;
        if (pool.size() >= 12) return;
        if (large()) {
            if (largeInPool >= 2 || jobs.length + data.length + states.length > 393216) return;
            largeInPool++;
        }
        pool.push(this);
    }
}
