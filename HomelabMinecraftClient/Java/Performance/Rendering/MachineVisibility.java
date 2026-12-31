package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

// For untransformed overworld-style draws only. The snapshot also verifies
// both view matrices, the current frame, and completion of the Metal pass.
public final class MachineVisibility {
    private static final boolean enabled = MetalOutput.TERRAIN && HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableMachineOcclusion");
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static int tests, pipes, paths;
    private MachineVisibility() {}

    public static boolean coarsePanel(BlockEntity panel, PoseStack pose) {
        if (!MachineLoad.usePanelLod() || !RenderSystem.isOnRenderThread()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || panel.getLevel() != mc.level || mc.screen != null || mc.hasSingleplayerServer()
                || mc.player == null || mc.getCameraEntity() != mc.player || ShadersModHelper.isShaderPackInUse()) return false;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return false;
        var p = panel.getBlockPos();
        var eye = camera.getPosition();
        return TrackVisibility.cameraTranslation(pose.last().pose(),p.getX()-eye.x,p.getY()-eye.y,p.getZ()-eye.z)
            && MachineLoad.reducePanel(p.distToCenterSqr(eye));
    }

    public static boolean hidden(BlockEntity be, PoseStack pose, int steps) {
        if (!enabled || steps < 0 || steps > 64 || !RenderSystem.isOnRenderThread()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || be.getLevel() != mc.level || ShadersModHelper.isShaderPackInUse()) return false;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return false;
        var p = be.getBlockPos();
        var eye = camera.getPosition();
        double x = p.getX()-eye.x, y = p.getY()-eye.y, z = p.getZ()-eye.z;
        if (!TrackVisibility.cameraTranslation(pose.last().pose(), x,y,z)) return false;
        // Each FactoryPanelConnection step moves half a block, before or
        // after the draw depending on the link direction. Include both ends,
        // slot offset, centered rotations, depth bias and the partial model.
        float radius = steps == 0 ? 2f : 2.5f + .5f * steps;
        if (x*x+y*y+z*z < (radius+4)*(radius+4)) return false;
        boolean occluded = MetalOutput.hidden((float)x+.5f,(float)y+.5f,(float)z+.5f,radius);
        if (profile) {
            if (occluded) { if (steps == 0) pipes++; else paths++; }
            if (++tests % 5000 == 0)
                System.err.println("[MachineVisibility] queries=" + tests + " pipes=" + pipes + " paths=" + paths);
        }
        return occluded;
    }
}
