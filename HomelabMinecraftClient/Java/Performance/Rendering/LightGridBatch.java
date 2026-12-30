package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.lang.invoke.*;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

public final class LightGridBatch {
    private static final MethodHandle FILL = lookup();
    private static final float[] params = new float[26];
    private static boolean logged;
    private static final boolean fused = org.joml.Math.fma(1f+0x1p-13f, 1f-0x1p-13f, -1f) != 0;

    private static MethodHandle lookup() {
        if (!HudBatch.enabled || Boolean.getBoolean("homelab.disableLightGrid")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("LightGrid");
            return MethodHandles.publicLookup().findStatic(bridge, "fill",
                MethodType.methodType(boolean.class, float[].class, ByteBuffer.class));
        } catch (ReflectiveOperationException unavailable) { return null; }
    }

    public static boolean update(long address, ClientLevel level, GameRenderer renderer,
               float partial, float sky, float torch, Vector3f tint, float night, float darkness, float darkGamma) {
        if (FILL == null || address == 0 || !RenderSystem.isOnRenderThread()
                || level.getClass() != ClientLevel.class || level != Minecraft.getInstance().level
                || level.effects().getClass() != DimensionSpecialEffects.OverworldEffects.class
                || level.effects().forceBrightLightmap() || ShadersModHelper.isShaderPackInUse()) return false;
        // Sample the transformed getter on every update, including Exposure's
        // live gamma offset. No light values persist between ticks.
        var dim = level.dimensionType();
        for (int i=0; i<16; ++i) params[i] = LightTexture.getBrightness(dim, i);
        params[16] = sky;
        params[17] = torch;
        params[18] = tint.x;
        params[19] = tint.y;
        params[20] = tint.z;
        params[21] = renderer.getDarkenWorldAmount(partial);
        params[22] = night;
        params[23] = darkness;
        params[24] = Math.max(0f, Minecraft.getInstance().options.gamma().get().floatValue() - darkGamma);
        params[25] = fused ? 1 : 0;
        try {
            boolean ok = (boolean)FILL.invokeExact(params, MemoryUtil.memByteBuffer(address, 1024));
            if (ok && !logged) {
                logged = true;
                System.err.println("[LightGrid] native 16x16 active fused=" + fused);
            }
            return ok;
        } catch (Throwable e) { throw new IllegalStateException("Light grid failed", e); }
    }
}
