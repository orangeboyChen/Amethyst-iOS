package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.nio.ByteOrder;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SpriteCoordinateExpander;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ModelPart.Cube.class, priority = 1100, remap = false)
abstract class CuboidMixin implements com.nowcent.homelab.minecraftclient.performance.NativePart {
    @Override public int[] homelab$partVertices() {
        if (homelab$capturing) return null;
        if (homelab$local == null) homelab$local = homelab$capture();
        return homelab$local;
    }

    @Unique private static Tesselator homelab$builder;
    @Unique private static boolean homelab$capturing;
    @Unique private int[] homelab$local;

    // Capture the renderer's existing winding, UVs and face mask once per
    // immutable cube. Never cache a world pose, atlas, tint or light value.
    @Unique
    private int[] homelab$capture() {
        homelab$capturing = true;
        try {
            if (homelab$builder == null) homelab$builder = new Tesselator(1024);
            BufferBuilder buffer = homelab$builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            ((ModelPart.Cube)(Object)this).compile(new PoseStack().last(), buffer, 0, 0, -1);
            try (MeshData mesh = buffer.build()) {
                if (mesh == null) return new int[0];
                var src = mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
                if (src.remaining() > 864 || src.remaining() % 144 != 0) return new int[0];
                int[] words = new int[src.remaining()/4];
                src.asIntBuffer().get(words);
                return words;
            }
        } finally {
            homelab$capturing = false;
        }
    }

    @Inject(method = "compile", at = @At("HEAD"), order = 900, cancellable = true, require = 1)
    private void homelab$cube(PoseStack.Pose pose, VertexConsumer consumer,
                               int light, int overlay, int color, CallbackInfo ci) {
        if (!MetalGeometry.enabled() || !RenderSystem.isOnRenderThread() || homelab$capturing
                || getClass() != (Class<?>)ModelPart.Cube.class || ShadersModHelper.isShaderPackInUse()) return;
        TextureAtlasSprite sprite = null;
        if (consumer.getClass() == SpriteCoordinateExpander.class) {
            SpriteAccess wrapper = (SpriteAccess)consumer;
            sprite = wrapper.homelab$sprite();
            consumer = wrapper.homelab$delegate();
        }
        if (consumer.getClass() != BufferBuilder.class) return;
        if (homelab$local == null) homelab$local = homelab$capture();
        if (homelab$local.length > 0 && MetalGeometry.cube(consumer, pose, sprite, homelab$local,
                light, overlay, ColorARGB.toABGR(color), ((PoseAccess)(Object)pose).homelab$trustedNormals()))
            ci.cancel();
    }
}
