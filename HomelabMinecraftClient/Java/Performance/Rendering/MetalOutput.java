package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.pipeline.RenderTarget;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

// Keep the launcher class out of the game's transformed class loader.
public final class MetalOutput {
    public static final boolean TERRAIN = Boolean.getBoolean("homelab.metalTerrain");
    private static final boolean PRESENT = Boolean.getBoolean("homelab.metalPresent");
    private static final MethodHandle FRAME = lookup(false);
    private static final MethodHandle STAGE = lookup(true);

    private static final float[] matrices = new float[32];
    private static final MethodHandle visibility = lookupVisibility();

    private static MethodHandle lookupVisibility() {
        if (!TERRAIN) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("MetalFrame");
            return MethodHandles.publicLookup().findStatic(bridge, "hidden",
                MethodType.methodType(boolean.class, float[].class, float.class, float.class, float.class, float.class));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public static boolean hidden(float x, float y, float z) { return hidden(x,y,z,2f); }

    public static boolean hidden(float x, float y, float z, float radius) {
        if (visibility == null) return false;
        RenderSystem.getProjectionMatrix().get(matrices, 0);
        RenderSystem.getModelViewMatrix().get(matrices, 16);
        try {
            return (boolean)visibility.invokeExact(matrices, x,y,z,radius);
        } catch (Throwable e) {
            throw new IllegalStateException("Metal depth query failed", e);
        }
    }

    public static void terrain(int phase, int buffer) {
        if (STAGE == null) return;
        try {
            STAGE.invokeExact(phase, buffer);
        } catch (Throwable failure) {
            throw new IllegalStateException("Metal terrain stage failed", failure);
        }
    }

    private static MethodHandle lookup(boolean stage) {
        if (!TERRAIN && (stage || !PRESENT)) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("MetalFrame");
            if (stage) return MethodHandles.publicLookup().findStatic(bridge, "terrain",
                MethodType.methodType(void.class, int.class, int.class));
            return MethodHandles.publicLookup().findStatic(bridge, "frame",
                MethodType.methodType(boolean.class, int.class, int.class, int.class, int.class, boolean.class));
        } catch (ReflectiveOperationException e) {
            System.err.println("Metal presenter unavailable: " + e);
            return null;
        }
    }

    public static boolean use(RenderTarget target, boolean present) {
        if ((present && !PRESENT) || FRAME == null || !(target instanceof MainTarget)) return false;
        try {
            if (!present && TERRAIN) terrain(-2, 0);
            return (boolean)FRAME.invokeExact(target.getColorTextureId(), target.frameBufferId,
                target.width, target.height, present);
        } catch (Throwable failure) {
            throw new IllegalStateException("Metal frame bridge failed", failure);
        }
    }
}
