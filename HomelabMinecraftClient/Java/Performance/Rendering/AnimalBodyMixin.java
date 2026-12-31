package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.NativePart;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.util.function.Consumer;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.minecraft.client.model.*;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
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

    @Shadow protected abstract Iterable<ModelPart> headParts();
    @Shadow protected abstract Iterable<ModelPart> bodyParts();
    @Unique private final ModelPart[] homelab$rig = new ModelPart[16];
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$rigs, homelab$multi;
    @Unique private int homelab$boneCount;
    @Unique private final int[][] homelab$adultMeshes = new int[16][];
    @Unique private int[] homelab$template;
    @Unique private Integer homelab$resident;
    @Unique private boolean homelab$uploaded;

    // Only the adult branch uses a single parent for both lists. Validate
    // everything before reserving vertices, so a rejected rig draws once.
    @Inject(method = "renderToBuffer", require = 1, allow = 1, cancellable = true,
        at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/model/AgeableListModel;headParts()Ljava/lang/Iterable;"))
    private void homelab$adult(PoseStack stack, VertexConsumer consumer, int light, int overlay, int color,
                                 CallbackInfo ci) {
        Class<?> model = getClass();
        if (!homelab$group || !ClientRenderOptions.animalRig ||
                (model != PigModel.class && model != CowModel.class && model != SheepModel.class
                    && model != SheepFurModel.class && model != ChickenModel.class)
                || consumer.getClass() != BufferBuilder.class || !MetalGeometry.enabled()
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()) return;
        var pose = stack.last();
        if ((pose.pose().properties() & Matrix4f.PROPERTY_AFFINE) == 0) return;
        // The five exact models above build their lists from final fields.
        // Keep the order per model, but always read current poses, visibility,
        // child maps and geometry. The baby branch owns separate scratch space.
        boolean reuse = ClientRenderOptions.animalTemplates;
        int n = reuse ? homelab$boneCount : 0;
        if (n == 0) {
            if (!(headParts() instanceof ImmutableList<ModelPart> head)
                    || !(bodyParts() instanceof ImmutableList<ModelPart> body)) return;
            int h = head.size();
            n = h + body.size();
            if (h < 1 || n <= h || n > homelab$rig.length) return;
            homelab$boneCount = 0;
            for (int i=0; i<n; i++) {
                ModelPart part = i < h ? head.get(i) : body.get(i-h);
                if (part.getClass() != ModelPart.class) return;
                homelab$rig[i] = part;
            }
            if (reuse) homelab$boneCount = n;
        }
        int words = 0;
        for (int i=0; i<n; i++) {
            int[] vertices = ((NativePart.Leaf)(Object)homelab$rig[i]).homelab$boneMesh();
            if (vertices == null || vertices.length == 0 || vertices.length % 216 != 0) return;
            if (homelab$adultMeshes[i] != vertices) {
                homelab$template = null;
                homelab$adultMeshes[i] = vertices;
            }
            words += vertices.length;
        }
        if (reuse && (homelab$template == null || homelab$template.length != words)) {
            int[] joined = new int[words];
            int at = 0;
            for (int i=0; i<n; i++) {
                int[] mesh = homelab$adultMeshes[i];
                System.arraycopy(mesh, 0, joined, at, mesh.length);
                at += mesh.length;
            }
            homelab$template = joined;
            homelab$uploaded = false;
            homelab$resident = null;
        }
        boolean retain = reuse && ClientRenderOptions.residentMeshes;
        if (retain && !homelab$uploaded) {
            homelab$resident = MetalGeometry.retainTemplate(homelab$template);
            homelab$uploaded = true;
        }
        if (!MetalGeometry.rig(consumer, pose, homelab$rig, homelab$adultMeshes, n, words,
                reuse ? homelab$template : null, retain ? homelab$resident : null, light, overlay, ColorARGB.toABGR(color),
                ((PoseAccess)(Object)pose).homelab$trustedNormals())) return;
        if (homelab$trace) {
            if (words > n*216) homelab$multi++;
            if (++homelab$rigs % 2000 == 0)
                System.err.println("[GeoTrace] adult rigs=" + homelab$rigs + " compound=" + homelab$multi);
        }
        ci.cancel();
    }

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
