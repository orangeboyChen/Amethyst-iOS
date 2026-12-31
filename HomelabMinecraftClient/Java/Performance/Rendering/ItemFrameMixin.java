package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.FrameWood;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import com.nowcent.homelab.minecraftclient.performance.TrackVisibility;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemFrameRenderer.class, remap = false)
abstract class ItemFrameMixin {
    @Unique private static final String RENDER = "render(Lnet/minecraft/world/entity/decoration/ItemFrame;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Unique private static final boolean homelab$frames = HudBatch.enabled && !Boolean.getBoolean("homelab.disableFrameBatch");
    @Unique private FrameWood homelab$wood;
    @Shadow public abstract Vec3 getRenderOffset(ItemFrame frame, float partial);

    // Preserve EntityRenderer's label and event work. The first push is
    // after that call and before any local pose changes.
    @Inject(method = RENDER, at = @At(value = "INVOKE", ordinal = 0,
        target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V"), cancellable = true, require = 1)
    private void homelab$frameVisible(ItemFrame frame, float yaw, float partial, PoseStack stack,
                                      MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!homelab$frames || !MetalOutput.TERRAIN || !RenderSystem.isOnRenderThread()
                || (frame.getClass() != ItemFrame.class && frame.getClass() != GlowItemFrame.class)
                || frame.isPassenger() || (!frame.getItem().isEmpty() && !frame.hasFramedMap())) return;
        Minecraft mc = Minecraft.getInstance();
        if (frame.level() != mc.level || mc.shouldEntityAppearGlowing(frame) || ShadersModHelper.isShaderPackInUse()) return;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return;
        Vec3 eye = camera.getPosition();
        double x = frame.getX()-eye.x, y = frame.getY()-eye.y, z = frame.getZ()-eye.z;
        if (x*x+y*y+z*z < 36) return;
        Vec3 offset = getRenderOffset(frame,partial);
        if (!TrackVisibility.cameraTranslation(stack.last().pose(), x+offset.x,y+offset.y,z+offset.z)) return;
        if (MetalOutput.hidden((float)x,(float)y,(float)z,1.25f)) ci.cancel();
    }

    @Redirect(method = RENDER, require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/block/ModelBlockRenderer;renderModel(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/resources/model/BakedModel;FFFII)V"))
    private void homelab$frameMesh(ModelBlockRenderer renderer, PoseStack.Pose pose, VertexConsumer consumer,
            BlockState state, BakedModel model, float r, float g, float b, int light, int overlay) {
        if (homelab$frames && state == null && r==1 && g==1 && b==1 && model.getClass() == SimpleBakedModel.class
                && consumer.getClass() == BufferBuilder.class && MetalGeometry.enabled()
                && RenderSystem.isOnRenderThread() && !ShadersModHelper.isShaderPackInUse()) {
            if (homelab$wood == null) homelab$wood = new FrameWood();
            if (homelab$wood.draw(renderer,pose,consumer,model,light,overlay,
                    ((PoseAccess)(Object)pose).homelab$trustedNormals())) return;
        }
        renderer.renderModel(pose,consumer,state,model,r,g,b,light,overlay);
    }
}
