package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.ChainMesh;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorRenderer", remap = false)
abstract class ChainMeshMixin {
    @Unique private static final boolean homelab$chainEnabled = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableChainBatch") && !Boolean.getBoolean("homelab.disableMeshBatch");
    @Unique private static final boolean homelab$traceChains = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static ChainMesh homelab$chainMesh;
    @Unique private static int homelab$chainCount;

    // Create still selects the buffer, mip mode, light, UV phase and pose.
    // Packages, guards and wheels are outside this helper.
    @Inject(method = "renderPart", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private static void homelab$chain(PoseStack stack, VertexConsumer consumer,
            float length, float ax, float az, float bx, float bz, float cx, float cz, float dx, float dz,
            float u1, float u2, float v1, float v2, int startLight, int endLight, boolean mip, CallbackInfo ci) {
        if (!homelab$chainEnabled || consumer.getClass() != BufferBuilder.class || !MetalGeometry.enabled()
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return;
        var pose = stack.last();
        if (!((PoseAccess)(Object)pose).homelab$trustedNormals()) return;
        if (homelab$chainMesh == null) homelab$chainMesh = new ChainMesh();
        ChainMesh mesh = homelab$chainMesh;
        mesh.prepare(pose,length,ax,az,bx,bz,cx,cz,dx,dz,u1,u2,v1,v2,startLight,endLight,mip);
        if (!MetalGeometry.machine(consumer,DefaultVertexFormat.BLOCK,mesh.vertices,mesh.state,-1,-1)) return;
        if (homelab$traceChains && ++homelab$chainCount % 1000 == 1)
            System.err.println("[Create] chain batches=" + homelab$chainCount);
        ci.cancel();
    }
}
