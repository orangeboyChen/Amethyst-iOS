package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.mixin.QuadSortAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.caffeinemc.mods.sodium.client.util.sorting.VertexSorters;
import org.lwjgl.system.MemoryUtil;

public final class QuadSortBatch {
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static boolean logged;
    private static final MethodHandle SORT = lookup();
    private static final ThreadLocal<ByteBuffer> scratch = new ThreadLocal<>();

    private static MethodHandle lookup() {
        if (Boolean.getBoolean("homelab.disableQuadSort")) return null;
        try {
            return MethodHandles.publicLookup().findStatic(
                ClassLoader.getSystemClassLoader().loadClass("QuadSort"), "sort",
                MethodType.methodType(boolean.class, ByteBuffer.class, int.class,
                    int.class, int.class, boolean.class, ByteBuffer.class));
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    public static boolean write(MeshData mesh, ByteBufferBuilder buffer, VertexSorting sort) {
        if (SORT == null || mesh.getClass() != MeshData.class) return false;
        boolean ortho = sort == VertexSorters.orthographicZ();
        if (!ortho && sort != VertexSorters.distance(0, 0, 0)) return false;
        MeshData.DrawState state = mesh.drawState();
        int vertices = state.vertexCount(), stride = state.format().getVertexSize();
        int width = state.indexType().bytes;
        if (state.mode() != VertexFormat.Mode.QUADS || vertices < 4 || (vertices & 3) != 0
                || state.format().getOffset(VertexFormatElement.POSITION) != 0
                || stride < 12 || (stride & 3) != 0 || (width != 2 && width != 4)) return false;
        ByteBuffer input = mesh.vertexBuffer();
        if (!input.isDirect() || input.position() != 0 || input.order() != ByteOrder.nativeOrder()
                || (long)vertices * stride > input.remaining()) return false;
        // Iris shares the builder between vertices and indices. Reserve can
        // move the vertex storage, so finish reading it before reserving.
        int bytes = vertices / 4 * 6 * width;
        ByteBuffer output = scratch.get();
        if (output == null || output.capacity() < bytes) {
            output = ByteBuffer.allocateDirect(Math.max(4096, bytes));
            scratch.set(output);
        }
        try {
            if (!(boolean)SORT.invokeExact(input, vertices, stride, width, ortho, output)) return false;
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof UnsatisfiedLinkError)) throw error;
            return false;
        }
        long dest = buffer.reserve(bytes);
        MemoryUtil.memCopy(MemoryUtil.memAddress(output), dest, bytes);
        ((QuadSortAccess)mesh).homelab$indices(buffer.build());
        if (profile && !logged) {
            logged = true;
            System.err.println("[QuadSort] native sort active faces=" + vertices/4 + " indexBytes=" + width);
        }
        return true;
    }
}
