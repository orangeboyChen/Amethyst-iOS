package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.BeltScroll;
import com.nowcent.homelab.minecraftclient.performance.CreateMeshState;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.StaticSpriteMesh;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.createmod.catnip.render.SpriteShiftEntry;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.TemplateMesh;
import net.createmod.ponder.mixin.client.accessor.RenderSystemAccessor;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer", remap = false)
abstract class CreatePreparedMeshMixin implements com.nowcent.homelab.minecraftclient.performance.NativePart.Spindle {
    @Shadow @Final private TemplateMesh template;
    @Shadow @Final private int[] shadeSwapVertices;
    @Shadow @Final private boolean invertFakeDiffuseNormal;
    @Shadow @Final private PoseStack transforms;
    @Shadow private boolean useLevelLight, disableDiffuse, hasCustomOverlay, hasCustomLight;
    @Shadow private int overlay, packedLight;
    @Shadow private float r, g, b, a;
    @Shadow private SuperByteBuffer.SpriteShiftFunc spriteShiftFunc;

    @Unique private static final boolean homelab$prepare = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableMeshBatch") && !Boolean.getBoolean("homelab.disablePreparedMesh");
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static final CreateMeshState homelab$state = new CreateMeshState();
    @Unique private static int homelab$prepared, homelab$scrolls;
    @Unique private static final float[] homelab$scroll = new float[6];
    @Unique private static final boolean homelab$beltBatch = homelab$prepare
        && !Boolean.getBoolean("homelab.disableBeltBatch");

    @Unique private StaticSpriteMesh homelab$staticSprite;
    @Unique private int[] homelab$uploaded;
    @Unique private Integer homelab$resident;
    @Unique private static final boolean homelab$staticBatch = homelab$prepare
        && !Boolean.getBoolean("homelab.disableStaticSpriteBatch");

    @Inject(method = "shiftUV(Lnet/createmod/catnip/render/SpriteShiftEntry;)Lnet/createmod/catnip/render/SuperByteBuffer;",
        at = @At("RETURN"), require = 1, allow = 1)
    private void homelab$trackShift(SpriteShiftEntry entry, CallbackInfoReturnable<SuperByteBuffer> ci) {
        if (!homelab$staticBatch || entry == null || entry.getClass() != SpriteShiftEntry.class
                || template.getClass() != TemplateMesh.class || template.vertexCount() > 256
                || !MetalGeometry.enabled() || !RenderSystem.isOnRenderThread()) return;
        if (homelab$staticSprite == null) homelab$staticSprite = new StaticSpriteMesh();
        homelab$staticSprite.capture(entry, spriteShiftFunc);
    }

    // BeltRenderer's single-offset overload delegates here with u = 0.
    // Keep scrolling distinct from shiftUV and shiftUVtoSheet.
    @Inject(method = "shiftUVScrolling(Lnet/createmod/catnip/render/SpriteShiftEntry;FF)Lnet/createmod/catnip/render/SuperByteBuffer;",
        at = @At("RETURN"), require = 1, allow = 1)
    private void homelab$trackScroll(SpriteShiftEntry entry, float u, float v, CallbackInfoReturnable<SuperByteBuffer> ci) {
        if (homelab$beltBatch && spriteShiftFunc != null && entry != null && entry.getClass() == SpriteShiftEntry.class
                && MetalGeometry.enabled() && RenderSystem.isOnRenderThread())
            spriteShiftFunc = new BeltScroll(spriteShiftFunc, entry, u, v);
    }

    // After the empty check, before Catnip multiplies its two poses. The
    // native batch owns copies of both matrices before the buffer is reset.
    @Inject(method = "renderInto", at = @At(value = "FIELD", ordinal = 0, target =
        "Lnet/createmod/catnip/render/ShadeSeparatingSuperByteBuffer;modelMat:Lorg/joml/Matrix4f;"),
        cancellable = true, require = 1, allow = 1)
    private void homelab$prepareMesh(PoseStack pose, VertexConsumer consumer, CallbackInfo ci) {
        if (homelab$submit(pose, consumer, -1, 0)) ci.cancel();
    }


    @Override
    public boolean homelab$instance(PoseStack pose, VertexConsumer consumer, int light, int axis,
                                    float time, float speed, float offset) {
        if (!homelab$prepare || !MetalGeometry.enabled() || light < 0 || consumer.getClass() != BufferBuilder.class
                || useLevelLight || disableDiffuse || hasCustomLight || hasCustomOverlay || spriteShiftFunc != null
                || r != 1 || g != 1 || b != 1 || a != 1 || shadeSwapVertices.length > 128
                || template.getClass() != TemplateMesh.class) return false;
        var local = transforms.last();
        var parent = pose.last();
        if ((local.pose().properties() & org.joml.Matrix4f.PROPERTY_IDENTITY) == 0
                || !CreateMeshState.unit(local.normal()) || CreateMeshState.mode(parent.pose(),local.pose()) == 0)
            return false;
        int[] data = ((TemplateMeshAccess)(Object)template).homelab$vertices();
        if (data.length < 36 || data.length > 65536*9 || data.length % 36 != 0
                || data.length != template.vertexCount()*9) return false;
        var lights = RenderSystemAccessor.catnip$getShaderLightDirections();
        if (lights[0].getClass() != Vector3f.class || lights[1].getClass() != Vector3f.class) return false;
        var parameters = homelab$state.prepare(parent.pose(), parent.normal(), lights,
            1, 1, 1, 1, invertFakeDiffuseNormal, shadeSwapVertices);
        // Only the exact, read-only Catnip template accepted above is
        // eligible. The owner is replaced when Create rebuilds the mesh.
        boolean retain = ClientRenderOptions.residentMeshes;
        if (retain && homelab$uploaded != data) {
            homelab$resident = MetalGeometry.retainTemplate(data);
            homelab$uploaded = data;
        }
        var section = com.nowcent.homelab.minecraftclient.performance.MachineSection.current;
        if (section != null) section.capture(data, homelab$resident, parameters, time);
        return MetalGeometry.instance(consumer, data, retain ? homelab$resident : null,
            parameters, light, axis, time, speed, offset);
    }

    @Override
    public boolean homelab$submit(PoseStack pose, VertexConsumer consumer, int axis, float angle) {
        if (!homelab$prepare || useLevelLight || disableDiffuse || shadeSwapVertices.length > 128
                || (hasCustomOverlay && overlay < 0) || (hasCustomLight && packedLight < 0)
                || consumer.getClass() != BufferBuilder.class || !MetalGeometry.enabled()
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return false;
        int[] data = ((TemplateMeshAccess)(Object)template).homelab$vertices();
        if (data.length < 36 || data.length > 65536 * 9 || data.length % 36 != 0
                || data.length != template.vertexCount() * 9) return false;
        float[] scroll = null;
        if (spriteShiftFunc instanceof BeltScroll belt) {
            if (!belt.pack(homelab$scroll)) return false;
            scroll = homelab$scroll;
        } else if (spriteShiftFunc != null) {
            if (homelab$staticSprite == null) return false;
            data = homelab$staticSprite.resolve(data, spriteShiftFunc);
            if (data == null) return false;
        }
        VertexFormat format = EntityVertex.FORMAT;
        if (VertexBufferWriter.tryOf(consumer, format) == null) {
            format = DefaultVertexFormat.BLOCK;
            if (VertexBufferWriter.tryOf(consumer, format) == null) return false;
        }
        if (format.getVertexSize() != (format == EntityVertex.FORMAT ? 36 : 32)) return false;
        Vector3f[] lights = RenderSystemAccessor.catnip$getShaderLightDirections();
        if (lights[0].getClass() != Vector3f.class || lights[1].getClass() != Vector3f.class) return false;
        var parent = pose.last();
        var local = transforms.last();
        int mode = CreateMeshState.mode(parent.pose(), local.pose());
        if (mode == 0) return false;
        float[] parameters = homelab$state.prepare(parent.pose(), parent.normal(), lights,
            r, g, b, a, invertFakeDiffuseNormal, shadeSwapVertices);
        if (!MetalGeometry.machine(consumer, format, data, parameters,
                hasCustomLight ? packedLight : -1, hasCustomOverlay ? overlay : -1, scroll, local, axis < 0 ? mode : 5 + axis, angle)) return false;
        ((SuperByteBuffer)(Object)this).reset();
        if (homelab$trace && scroll != null && ++homelab$scrolls == 1)
            System.err.println("[Create] native scrolling mesh vertices=" + data.length / 9);
        if (homelab$trace && ++homelab$prepared % 1000 == 0)
            System.err.println("[Create] native poses=" + homelab$prepared
                + " scrolling=" + homelab$scrolls + " light normalizations=" + homelab$state.normalizations());
        return true;
    }
}
