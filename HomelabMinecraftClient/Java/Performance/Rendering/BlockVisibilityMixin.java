package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import com.nowcent.homelab.minecraftclient.performance.DepthBudget;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import org.spongepowered.asm.mixin.Unique;
import com.nowcent.homelab.minecraftclient.performance.CompactMachines;
import com.nowcent.homelab.minecraftclient.performance.TrackVisibility;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import com.nowcent.homelab.minecraftclient.performance.NativePart;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockEntityRenderDispatcher.class, remap = false)
abstract class BlockVisibilityMixin {
    // Inside tryRender, after dispatcher validity, distance and occlusion checks.
    // Keep Sodium's damage overlay, glow handling and pose stack intact.
    @Inject(method = "setupAndRender", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private static void homelab$machine(BlockEntityRenderer<?> renderer, BlockEntity entity, float partial,
                                         PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (ClientRenderOptions.fastMachines && renderer instanceof NativePart.Machine machine
                && machine.homelab$drawMachine(entity, pose, buffers)) ci.cancel();
    }

    @Unique private final DepthBudget homelab$depth = new DepthBudget();
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$visibility(BlockEntity entity, float partial, PoseStack pose,
                                     MultiBufferSource buffers, CallbackInfo ci) {
        if (!MetalOutput.TERRAIN || !RenderSystem.isOnRenderThread()) return;
        if (ClientRenderOptions.adaptive && !homelab$depth.probe()) return;
        Class<?> type = entity.getClass();
        boolean standard = type == ChestBlockEntity.class || type == BedBlockEntity.class || type == BannerBlockEntity.class
                || type == SignBlockEntity.class || type == HangingSignBlockEntity.class;
        if (!standard && !CompactMachines.eligible(type)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || entity.getLevel() != mc.level || ShadersModHelper.isShaderPackInUse()) return;
        BlockPos anchor = entity.getBlockPos();
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double x = anchor.getX()-eye.x, y = anchor.getY()-eye.y, z = anchor.getZ()-eye.z;
        if (x*x+y*y+z*z < 36 || !TrackVisibility.cameraTranslation(pose.last().pose(), x,y,z)) return;
        float cx = (float)x+.5f, cy = (float)y+.5f, cz = (float)z+.5f;
        boolean hidden = standard ? MetalOutput.hidden(cx,cy,cz) : CompactMachines.occluded(entity,cx,cy,cz);
        if (ClientRenderOptions.adaptive) homelab$depth.record(hidden);
        if (hidden) ci.cancel();
    }
}
