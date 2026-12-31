package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

public final class MeshWriter {
    private static final MethodHandle transform = lookup();
    // Pose (16), normal (9), two lights (6), tint (4), fake normal (1),
    // shade boundary count (1), then up to 128 vertex indices.
    private static final float[] state = new float[37 + 128];
    private static ByteBuffer output;
    private static boolean busy;
    private static int logged;

    private static MethodHandle lookup() {
        if (!HudBatch.enabled || Boolean.getBoolean("homelab.disableMeshBatch")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("MeshBatch");
            return MethodHandles.publicLookup().findStatic(bridge, "transform",
                MethodType.methodType(boolean.class, int[].class, float[].class, int.class,
                                      int.class, int.class, ByteBuffer.class));
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    public static boolean write(VertexConsumer consumer, int[] data, int[] boundaries, boolean invert,
                                Matrix4f model, Matrix3f normal,
                                Vector3f sun, Vector3f fill, float r, float g, float b, float a,
                                int light, int overlay) throws Throwable {
        if (transform == null || !RenderSystem.isOnRenderThread() || busy || data.length < 36
                || boundaries.length > 128 || data.length > 65536 * 9 || data.length % 36 != 0)
            return false;
        // Sodium requires an exact format match. Rails use BLOCK (no overlay),
        // while other Create parts can use NEW_ENTITY.
        VertexFormat format = EntityVertex.FORMAT;
        VertexBufferWriter writer = VertexBufferWriter.tryOf(consumer, format);
        if (writer == null) {
            format = DefaultVertexFormat.BLOCK;
            writer = VertexBufferWriter.tryOf(consumer, format);
        }
        int stride = format.getVertexSize();
        if (writer == null || stride != (format == EntityVertex.FORMAT ? 36 : 32)) return false;
        busy = true;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int bytes = data.length / 9 * stride;
            if (output == null || output.capacity() < bytes)
                output = ByteBuffer.allocateDirect(Math.max(65536, Integer.highestOneBit(bytes - 1) << 1));
            model.get(state);
            normal.get(state, 16);
            state[25] = sun.x; state[26] = sun.y; state[27] = sun.z;
            state[28] = fill.x; state[29] = fill.y; state[30] = fill.z;
            state[31] = r; state[32] = g; state[33] = b; state[34] = a;
            state[35] = invert ? -1 : 1;
            state[36] = boundaries.length;
            for (int i = 0; i < boundaries.length; i++) state[37 + i] = boundaries[i];
            if (MetalGeometry.machine(consumer, format, data, state, light, overlay)) return true;
            if (!(boolean)transform.invokeExact(data, state, light, overlay, stride, output)) return false;
            writer.push(stack, MemoryUtil.memAddress(output), data.length / 9, format);
            int flag = stride == 32 ? 1 : 2;
            if ((logged & flag) == 0) {
                System.err.println("[HOMELAB] native mesh batch stride=" + stride);
                logged |= flag;
            }
            return true;
        } finally {
            busy = false;
        }
    }
}
