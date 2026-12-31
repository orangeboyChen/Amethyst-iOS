package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

public final class HudBatch {
    private static Tesselator tessellator;
    private static BufferBuilder vertices;
    private static ResourceLocation atlas;
    // Only the selected HUD loops use this buffer, on the render thread.
    // The shared game tessellator must remain available to other overlays.
    public static final boolean enabled = System.getProperty("java.vm.name", "").contains("Zero")
        && !Boolean.getBoolean("homelab.disableRenderCache");
    public static boolean active;

    public static void quad(ResourceLocation texture, Matrix4f m, int x, int right, int y, int bottom,
                     int z, float u, float u1, float v, float v1) {
        if (!texture.equals(atlas)) {
            flush();
            if (tessellator == null) tessellator = new Tesselator(4096);
            vertices = tessellator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            atlas = texture;
        }
        vertices.addVertex(m, x, y, z).setUv(u, v);
        vertices.addVertex(m, x, bottom, z).setUv(u, v1);
        vertices.addVertex(m, right, bottom, z).setUv(u1, v1);
        vertices.addVertex(m, right, y, z).setUv(u1, v);
    }

    // libIPN draws each marker with depth disabled, then restores it.
    // Keep that state for the deferred draw and leave empty slots untouched.
    public static void flushIndicators() {
        if (vertices == null) return;
        RenderSystem.disableDepthTest();
        try {
            flush();
        } finally {
            RenderSystem.enableDepthTest();
        }
    }

    public static void flush() {
        if (vertices == null) return;
        RenderSystem.setShaderTexture(0, atlas);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        BufferUploader.drawWithShader(vertices.buildOrThrow());
        vertices = null;
        atlas = null;
    }
}
