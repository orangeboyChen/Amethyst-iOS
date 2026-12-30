package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.nowcent.homelab.minecraftclient.performance.ChestGeometry;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.util.IdentityHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SpriteCoordinateExpander;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChestRenderer.class, remap = false)
abstract class ChestRendererMixin {
    @Unique private static boolean homelab$reported;
    @Unique private final IdentityHashMap<ModelPart, ChestGeometry> homelab$models = new IdentityHashMap<>();
    @Unique private final Quaternionf[] homelab$facings = new Quaternionf[4];

    // PoseStack.mulPose only reads its quaternion. Retain the game's actual
    // rotation results, avoiding new quaternions and trig in a chest room.
    @Redirect(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
        at = @At(value = "INVOKE", target = "Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;"),
        require = 1, allow = 1)
    private Quaternionf homelab$facing(Axis axis, float angle) {
        int index = (int)(angle / -90f);
        if (getClass() != (Class<?>)ChestRenderer.class || axis != Axis.YP || index < 0 || index >= 4 || angle != index * -90f
                || !MetalGeometry.enabled() || !RenderSystem.isOnRenderThread())
            return axis.rotationDegrees(angle);
        Quaternionf rotation = homelab$facings[index];
        if (rotation == null) homelab$facings[index] = rotation = axis.rotationDegrees(angle);
        return rotation;
    }

    @Unique
    private static ModelPart.Cube homelab$plainPart(ModelPart part) {
        if (!ChestGeometry.closed(part)) return null;
        ChestPartAccess access = (ChestPartAccess)(Object)part;
        var cubes = access.homelab$chestCubes();
        if (!access.homelab$chestChildren().isEmpty() || cubes.size() != 1) return null;
        var cube = cubes.get(0);
        return cube.getClass() == ModelPart.Cube.class ? cube : null;
    }

    // Inject after the lid and lock angles are assigned. The original
    // double-block combiner, seasonal texture and per-frame light stay live.
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;FII)V",
        at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"),
        cancellable = true, require = 1)
    private void homelab$closedChest(PoseStack stack, VertexConsumer consumer, ModelPart lid, ModelPart lock,
                                     ModelPart bottom, float opening, int light, int overlay, CallbackInfo ci) {
        if (opening != 0 || getClass() != (Class<?>)ChestRenderer.class || !MetalGeometry.enabled()
                || consumer.getClass() != SpriteCoordinateExpander.class || !RenderSystem.isOnRenderThread()
                || ShadersModHelper.isShaderPackInUse()) return;
        var wrapper = (SpriteAccess)consumer;
        var delegate = wrapper.homelab$delegate();
        var sprite = wrapper.homelab$sprite();
        if (delegate.getClass() != BufferBuilder.class || sprite.getClass() != TextureAtlasSprite.class) return;
        var name = sprite.contents().name();
        if (!"minecraft".equals(name.getNamespace())) return;
        switch (name.getPath()) {
            case "entity/chest/normal", "entity/chest/normal_left", "entity/chest/normal_right",
                 "entity/chest/trapped", "entity/chest/trapped_left", "entity/chest/trapped_right",
                 "entity/chest/christmas", "entity/chest/christmas_left", "entity/chest/christmas_right",
                 "entity/chest/ender" -> { }
            default -> { return; }
        }
        var a = homelab$plainPart(lid);
        var b = homelab$plainPart(lock);
        var c = homelab$plainPart(bottom);
        if (a == null || b == null || c == null) return;
        ChestGeometry model = homelab$models.get(lid);
        if (model == null) {
            int[] words = ChestGeometry.capture(lid, lock, bottom);
            if (words == null && "1".equals(System.getenv("HOMELAB_PROFILE")))
                System.err.println("[Chest] non-standard vertex stream, keeping original draw");
            model = new ChestGeometry(new ChestGeometry.Part(lid, a), new ChestGeometry.Part(lock, b),
                new ChestGeometry.Part(bottom, c), words);
            homelab$models.put(lid, model);
        }
        if (model.vertices() == null || !model.lid().matches(lid, a) || !model.lock().matches(lock, b)
                || !model.bottom().matches(bottom, c)) return;
        var pose = stack.last();
        if (MetalGeometry.cube(delegate, pose, sprite, model.vertices(), light, overlay, -1,
                ((PoseAccess)(Object)pose).homelab$trustedNormals())) {
            if (!homelab$reported) {
                homelab$reported = true;
                if ("1".equals(System.getenv("HOMELAB_PROFILE"))) System.err.println("[Chest] closed geometry active");
            }
            ci.cancel();
        }
    }
}
