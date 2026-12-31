package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import com.nowcent.homelab.minecraftclient.performance.TrackVisibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.trains.track.TrackRenderer", remap = false)
abstract class TrackVisibilityMixin {
    @Unique private static boolean homelab$reportedCulling;

    // Create marks tracks as global block entities. The block at the start
    // can be behind the camera while the middle of the curve is still visible.
    @Inject(method = "renderBezierTurn", at = @At("HEAD"), cancellable = true, require = 1)
    private static void homelab$visibleTurn(Level level, BezierConnection turn, PoseStack pose,
                                            VertexConsumer consumer, CallbackInfo ci) {
        if (!HudBatch.enabled || !turn.isPrimary() || turn.getMaterial() != TrackMaterial.ANDESITE
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return;
        Minecraft client = Minecraft.getInstance();
        if (level != client.level || level == null) return;
        Frustum frustum = client.levelRenderer.getFrustum();
        if (frustum == null) return;
        // Sublevels, previews and transformed renders may use a different
        // coordinate system. Accept only Sodium's ordinary camera translation.
        Matrix4f model = pose.last().pose();
        BlockPos anchor = turn.bePositions.getFirst();
        Vec3 eye = client.gameRenderer.getMainCamera().getPosition();
        if (!TrackVisibility.cameraTranslation(model, anchor.getX() - eye.x,
                anchor.getY() - eye.y, anchor.getZ() - eye.z)) return;
        // The curve bounds already include a 1.375-block margin. Leave
        // another two blocks for girders, smoothing and edge precision.
        AABB bounds = turn.getBounds().inflate(2.0);
        if (bounds.hasNaN() || frustum.isVisible(bounds)) return;
        if (!TrackVisibility.outside(RenderSystem.getProjectionMatrix(), RenderSystem.getModelViewMatrix(),
                bounds.minX - eye.x, bounds.minY - eye.y, bounds.minZ - eye.z,
                bounds.maxX - eye.x, bounds.maxY - eye.y, bounds.maxZ - eye.z)) return;
        if (!homelab$reportedCulling) {
            homelab$reportedCulling = true;
            System.err.println("[HOMELAB] offscreen track culling active");
        }
        ci.cancel();
    }
}
