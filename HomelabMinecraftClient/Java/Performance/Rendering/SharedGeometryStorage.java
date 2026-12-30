package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

// Access the application bridge without linking game classes into its loader.
public final class SharedGeometryStorage {
    public interface Owner { long homelab$promote(long last); }
    static final int VERTICES = System.getenv("HOMELAB_PREFER_GPU_BATCHES") == null ? 98304 : 16384;
    private static final MethodHandle allocate, release;
    static {
        MethodHandle alloc = null, free = null;
        try {
            Class<?> mesh = ClassLoader.getSystemClassLoader().loadClass("MeshBatch");
            free = MethodHandles.publicLookup().findStatic(mesh, "release",
                MethodType.methodType(boolean.class, long.class));
            alloc = MethodHandles.publicLookup().findStatic(mesh, "allocate",
                MethodType.methodType(long.class, int.class));
        } catch (ReflectiveOperationException unavailable) {
            // Ordinary LWJGL allocations remain valid without the bridge.
        }
        allocate = alloc;
        release = free;
    }

    public static long acquire(long size) {
        if (allocate == null || size < 448 * 1024 || size > 16 * 1024 * 1024
                || !RenderSystem.isOnRenderThread() || !MetalGeometry.enabled()) return 0;
        try {
            return (long)allocate.invokeExact((int)size);
        } catch (Throwable failure) {
            throw new IllegalStateException("Metal buffer allocation failed", failure);
        }
    }

    public static void release(long ptr) {
        try {
            if (!(boolean)release.invokeExact(ptr)) throw new IllegalStateException("Unknown Metal buffer");
        } catch (Throwable failure) {
            throw new IllegalStateException("Metal buffer release failed", failure);
        }
    }
}
