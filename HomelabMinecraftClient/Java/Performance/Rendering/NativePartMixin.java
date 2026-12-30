package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.NativePart;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.util.List;
import java.util.Map;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ModelPart.class, remap = false)
abstract class NativePartMixin implements NativePart.Leaf {
    @Shadow @Final private List<ModelPart.Cube> cubes;
    @Shadow @Final private Map<String,ModelPart> children;
    @Shadow public boolean visible, skipDraw;
    @Shadow public float x, y, z, xRot, yRot, zRot, xScale, yScale, zScale;
    @Unique private static final boolean homelab$nativeParts = !Boolean.getBoolean("homelab.disableNativeParts");

    @Override
    public int[] homelab$bodyCube() {
        if (!visible || skipDraw || !children.isEmpty() || cubes.size() != 1
                || xScale != 1 || yScale != 1 || zScale != 1
                || !(Math.abs(xRot) <= 6.284f && Math.abs(yRot) <= 6.284f && Math.abs(zRot) <= 6.284f))
            return null;
        ModelPart.Cube cube = cubes.get(0);
        return cube.getClass() == ModelPart.Cube.class ? ((NativePart)(Object)cube).homelab$partVertices() : null;
    }

    @Unique private ModelPart.Cube[] homelab$pieces;
    @Unique private int[] homelab$joined;
    @Unique private List<ModelPart.Cube> homelab$frozenList;
    @Unique private int[] homelab$frozenMesh;

    // Multiple cubes on one bone share one transform. Check ordered cube
    // identities every draw, even if a mod mutates the existing list in place.
    @Override
    public int[] homelab$boneMesh() {
        // Vanilla baked lists are immutable. Identity is sufficient only
        // for those lists. Mutable replacements still check every cube.
        if (ClientRenderOptions.animalTemplates && cubes == homelab$frozenList) {
            return visible && !skipDraw && children.isEmpty() && xScale == 1 && yScale == 1 && zScale == 1
                && xRot >= -6.284f && xRot <= 6.284f && yRot >= -6.284f && yRot <= 6.284f
                && zRot >= -6.284f && zRot <= 6.284f ? homelab$frozenMesh : null;
        }
        int count = cubes.size();
        if (count == 1) {
            var mesh = homelab$bodyCube();
            if (ClientRenderOptions.animalTemplates && mesh != null && cubes instanceof ImmutableList<?>) {
                homelab$frozenList = cubes;
                homelab$frozenMesh = mesh;
            }
            return mesh;
        }
        if (count < 2 || count > 8 || !visible || skipDraw || !children.isEmpty()
                || xScale != 1 || yScale != 1 || zScale != 1
                || !(Math.abs(xRot) <= 6.284f && Math.abs(yRot) <= 6.284f && Math.abs(zRot) <= 6.284f))
            return null;
        if (homelab$pieces != null && homelab$pieces.length == count) {
            int i = 0;
            while (i < count && cubes.get(i) == homelab$pieces[i]) i++;
            if (i == count) return homelab$joined;
        }
        var pieces = new ModelPart.Cube[count];
        int[] joined = new int[count*216];
        for (int i = 0; i < count; i++) {
            var cube = cubes.get(i);
            if (cube.getClass() != ModelPart.Cube.class) return null;
            var data = ((NativePart)(Object)cube).homelab$partVertices();
            if (data == null || data.length != 216) return null;
            pieces[i] = cube;
            System.arraycopy(data, 0, joined, 216*i, 216);
        }
        homelab$pieces = pieces;
        if (ClientRenderOptions.animalTemplates && cubes instanceof ImmutableList<?>) {
            homelab$frozenList = cubes;
            homelab$frozenMesh = joined;
        }
        return homelab$joined = joined;
    }

    // Only leaf parts can avoid pushing a child pose onto the Java stack.
    // The native draw owns the parent snapshot and six local transform values.
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
        at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$part(PoseStack stack, VertexConsumer consumer, int light, int overlay, int color, CallbackInfo ci) {
        if (!homelab$nativeParts || consumer.getClass() != BufferBuilder.class
                || !MetalGeometry.enabled() || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return;
        var pose = stack.last();
        if ((pose.pose().properties() & Matrix4f.PROPERTY_AFFINE) == 0) return;
        int[] vertices = homelab$bodyCube();
        if (vertices != null && vertices.length != 0 && MetalGeometry.part(consumer, pose, vertices, light, overlay,
                ColorARGB.toABGR(color), ((PoseAccess)(Object)pose).homelab$trustedNormals(),
                x*.0625f, y*.0625f, z*.0625f, xRot, yRot, zRot)) ci.cancel();
    }
}
