package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.FactoryPathTransform;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import dev.engine_room.flywheel.lib.transform.Affine;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelRenderer", remap = false)
abstract class FactoryPathMixin {
    @Unique private static final String ROTATE = "Lnet/createmod/catnip/render/SuperByteBuffer;rotateCentered(FLnet/minecraft/core/Direction;)Ldev/engine_room/flywheel/lib/transform/Affine;";
    @Unique private static final FactoryPathTransform homelab$path = new FactoryPathTransform();
    @Unique private static final boolean homelab$enabled = HudBatch.enabled && !Boolean.getBoolean("homelab.disableFactoryPath");
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static float homelab$yaw, homelab$pitch;
    @Unique private static int homelab$segments;

    @Unique
    private static boolean homelab$standard(SuperByteBuffer buffer) {
        return homelab$enabled && buffer.getClass() == ShadeSeparatingSuperByteBuffer.class
            && RenderSystem.isOnRenderThread();
    }

    // In pinned Create 6.0.10 this is one uninterrupted fluent call chain:
    // UP(yaw), EAST(pitch), UP(pi). Defer only the first two on the render
    // thread. Everything after the chain, including all intermediate path
    // segments, animation, UV shifts and per-segment light, runs unchanged.
    @Redirect(method = "renderPath", at = @At(value = "INVOKE", target = ROTATE, ordinal = 0), require = 1)
    private static Affine<?> homelab$yaw(SuperByteBuffer buffer, float angle, Direction axis) {
        if (!homelab$standard(buffer)) return buffer.rotateCentered(angle, axis);
        homelab$yaw = angle;
        return buffer;
    }

    @Redirect(method = "renderPath", at = @At(value = "INVOKE", target = ROTATE, ordinal = 1), require = 1)
    private static Affine<?> homelab$pitch(SuperByteBuffer buffer, float angle, Direction axis) {
        if (!homelab$standard(buffer)) return buffer.rotateCentered(angle, axis);
        homelab$pitch = angle;
        return buffer;
    }

    @Redirect(method = "renderPath", at = @At(value = "INVOKE", target = ROTATE, ordinal = 2), require = 1)
    private static Affine<?> homelab$orient(SuperByteBuffer buffer, float angle, Direction axis) {
        if (!homelab$standard(buffer)) return buffer.rotateCentered(angle, axis);
        homelab$path.apply(buffer, homelab$yaw, homelab$pitch, angle);
        if (homelab$trace && ++homelab$segments % 1000 == 0)
            System.err.println("[Factory] segments=" + homelab$segments + " orientation hits=" + homelab$path.hits());
        return buffer;
    }
}
