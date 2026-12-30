package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.MeshWriter;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.TemplateMesh;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer", remap = false)
abstract class CreateMeshMixin {
    @Shadow @Final private TemplateMesh template;
    @Shadow @Final private int[] shadeSwapVertices;
    @Shadow @Final private boolean invertFakeDiffuseNormal;
    @Shadow @Final private Matrix4f modelMat;
    @Shadow @Final private Matrix3f normalMat;
    @Shadow @Final private Vector3f lightDir0, lightDir1;
    @Shadow private boolean useLevelLight, disableDiffuse, hasCustomOverlay, hasCustomLight;
    @Shadow private int overlay, packedLight;
    @Shadow private float r, g, b, a;
    @Shadow private SuperByteBuffer.SpriteShiftFunc spriteShiftFunc;

    // Keep Create's pose composition and normalized light vectors. Replace only
    // the vertex loop used by fixed-light parts such as rails.
    @Inject(method = "renderInto", at = @At(value = "INVOKE",
            target = "Lnet/createmod/catnip/render/TemplateMesh;vertexCount()I"),
            cancellable = true, require = 1, allow = 1)
    private void homelab$batch(PoseStack pose, VertexConsumer consumer, CallbackInfo ci) throws Throwable {
        if (useLevelLight || disableDiffuse || spriteShiftFunc != null
                || ShadersModHelper.isShaderPackInUse() || (hasCustomOverlay && overlay < 0)
                || (hasCustomLight && packedLight < 0)) return;
        int[] data = ((TemplateMeshAccess)(Object)template).homelab$vertices();
        if (data.length != template.vertexCount() * 9) return;
        if (MeshWriter.write(consumer, data, shadeSwapVertices, invertFakeDiffuseNormal,
                modelMat, normalMat, lightDir0, lightDir1,
                r, g, b, a, hasCustomLight ? packedLight : -1, hasCustomOverlay ? overlay : -1)) {
            ((SuperByteBuffer)(Object)this).reset();
            ci.cancel();
        }
    }
}
