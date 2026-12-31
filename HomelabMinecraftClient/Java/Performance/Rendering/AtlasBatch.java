package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.mixin.LightImageAccess;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.lang.invoke.*;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL11.*;

// Render thread only. Copy the pixels immediately, before another ticker can
// replace the interpolation scratch image. No NativeImage pointer escapes.
public final class AtlasBatch {
    private static final MethodHandle SEND = lookup();
    private static final int[] regions = new int[256 * 4];
    private static ByteBuffer pixels;
    private static int count, used, atlas;
    private static MethodHandle lookup() {
        if (!MetalOutput.TERRAIN || Boolean.getBoolean("homelab.disableAtlasBatch")) return null;
        try {
            return MethodHandles.publicLookup().findStatic(ClassLoader.getSystemClassLoader().loadClass("MetalFrame"),
                "atlas", MethodType.methodType(boolean.class, int.class, ByteBuffer.class, int[].class, int.class));
        } catch (ReflectiveOperationException unavailable) { return null; }
    }

    public static int begin(TextureAtlas texture) {
        if (SEND == null || !RenderSystem.isOnRenderThread()) return -1;
        int old = atlas;
        if (old != 0) flush();
        atlas = texture.getClass() == TextureAtlas.class && TextureAtlas.LOCATION_BLOCKS.equals(texture.location())
                && !ShadersModHelper.isShaderPackInUse() ? texture.getId() : 0;
        return old;
    }

    public static void end(int old) {
        if (old < 0) return;
        try { flush(); } finally { atlas = old; }
    }

    public static boolean append(NativeImage image, int x, int y, int sx, int sy, int w, int h) {
        if (atlas == 0 || !RenderSystem.isOnRenderThread()) return false;
        if (image == null || image.getClass() != NativeImage.class || image.format() != NativeImage.Format.RGBA
                || w <= 0 || w > 128 || h <= 0 || h > 128 || x < 0 || y < 0 || sx != 0
                || sy < 0 || w != image.getWidth() || sy > image.getHeight()-h) {
            flush();
            return false;
        }
        long src = ((LightImageAccess)(Object)image).homelab$lightAddress();
        if (src == 0) { flush(); return false; }
        if (pixels == null) pixels = ByteBuffer.allocateDirect(512*1024);
        int bytes = w*h*4;
        if (count == 256 || used+bytes > pixels.capacity()) flush();
        MemoryUtil.memCopy(src + (long)sy*w*4, MemoryUtil.memAddress(pixels)+used, bytes);
        int i = count++ * 4;
        regions[i] = x; regions[i+1] = y; regions[i+2] = w; regions[i+3] = h;
        used += bytes;
        return true;
    }

    // Negative names request an in-queue pixel transfer. The JNI bridge
    // copies into GL-owned storage before returning.
    private static final int[] LIGHT = {0, 0, 16, 16};
    public static boolean light(DynamicTexture texture, NativeImage image) {
        if (!ClientRenderOptions.atlasWork || SEND == null || !RenderSystem.isOnRenderThread()
                || atlas != 0 || texture.getClass() != DynamicTexture.class || texture.getPixels() != image
                || image == null || image.getClass() != NativeImage.class || image.getWidth() != 16
                || image.getHeight() != 16 || image.format() != NativeImage.Format.RGBA
                || ShadersModHelper.isShaderPackInUse()) return false;
        long src = ((LightImageAccess)(Object)image).homelab$lightAddress();
        if (src == 0) return false;
        texture.bind();
        try {
            return (boolean)SEND.invokeExact(-texture.getId(), MemoryUtil.memByteBuffer(src, 1024), LIGHT, 1);
        } catch (Throwable e) {
            throw new IllegalStateException("Light map upload failed", e);
        }
    }

    private static void flush() {
        if (count == 0) return;
        try {
            if (ClientRenderOptions.atlasWork && (boolean)SEND.invokeExact(-atlas, pixels, regions, count)) return;
            if ((boolean)SEND.invokeExact(atlas, pixels, regions, count)) return;
            // A missing shared image or fence keeps the original GL route.
            GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            GlStateManager._texParameter(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            GlStateManager._pixelStore(GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL_UNPACK_ALIGNMENT, 4);
            long address = MemoryUtil.memAddress(pixels);
            for (int i = 0; i < count*4; i += 4) {
                int w = regions[i+2], h = regions[i+3];
                GlStateManager._texSubImage2D(GL_TEXTURE_2D, 0, regions[i], regions[i+1], w, h,
                                            GL_RGBA, GL_UNSIGNED_BYTE, address);
                address += w*h*4L;
            }
        } catch (Throwable e) {
            throw new IllegalStateException("Block atlas upload failed", e);
        } finally { count = used = 0; }
    }
}
