package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.NativePart;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.util.function.Consumer;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = AgeableListModel.class, remap = false)
abstract class AnimalBodyMixin {
    @Unique private static final boolean homelab$group =
        !Boolean.getBoolean("homelab.disableNativeParts") && !Boolean.getBoolean("homelab.disableAnimalGroups");
    @Unique private final int[][] homelab$meshes = new int[16][];

    // The enclosing model has already applied the correct baby head/body
    // transform. Never reorder parts or bypass a custom Iterable.forEach.
    @Redirect(method = "renderToBuffer", require = 4, allow = 4, at = @At(value = "INVOKE",
        target = "Ljava/lang/Iterable;forEach(Ljava/util/function/Consumer;)V"))
    private void homelab$draw(Iterable<ModelPart> parts, Consumer<ModelPart> original,
            PoseStack stack, VertexConsumer consumer, int light, int overlay, int color) {
        if (!homelab$group || !(parts instanceof ImmutableList<ModelPart> list)
                || list.size() < 2 || list.size() > 16 || consumer.getClass() != BufferBuilder.class
                || !MetalGeometry.enabled() || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()
                || (stack.last().pose().properties() & Matrix4f.PROPERTY_AFFINE) == 0) {
            parts.forEach(original);
            return;
        }
        int size = list.size(), first = 0;
        for (int i = 0; i <= size; ++i) {
            ModelPart part = i == size ? null : list.get(i);
            if (part != null && part.getClass() == ModelPart.class) {
                int[] vertices = ((NativePart.Leaf)(Object)part).homelab$bodyCube();
                if (vertices != null && vertices.length == 216) {
                    homelab$meshes[i] = vertices;
                    continue;
                }
            }
            if (i > first) {
                var pose = stack.last();
                if (i-first == 1 || !MetalGeometry.body(consumer, pose, list, homelab$meshes, first, i,
                        light, overlay, ColorARGB.toABGR(color), ((PoseAccess)(Object)pose).homelab$trustedNormals()))
                    for (int k=first; k<i; ++k) original.accept(list.get(k));
            }
            if (i < size) original.accept(part);
            first = i+1;
        }
    }
}
