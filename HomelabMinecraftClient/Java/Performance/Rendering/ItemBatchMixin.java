package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import java.util.List;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.client.model.quad.BakedQuadView;
import net.caffeinemc.mods.sodium.client.render.immediate.model.BakedModelEncoder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Sodium handles compatible writers inside its own wrapper without calling
// renderQuadList. Hook that merged helper, leaving incompatible writers alone.
@Mixin(value = ItemRenderer.class, priority = 1100, remap = false)
abstract class ItemBatchMixin {
    @Shadow @Final private ItemColors itemColors;

    // NeoForge already selected this exact pass, transform, layer and
    // writer. Leave custom models, glint, tints and shader packs untouched.
    @Inject(method="renderModelLists",at=@At("HEAD"),cancellable=true,require=1)
    private void homelab$simple(BakedModel model, ItemStack stack, int light, int overlay,
            PoseStack poses, VertexConsumer writer, CallbackInfo ci) {
        if (!ClientRenderOptions.drawReuse || !ClientRenderOptions.plainItems || !HudBatch.enabled
                || model.getClass()!=SimpleBakedModel.class || writer.getClass()!=BufferBuilder.class
                || !MetalGeometry.enabled() || ShadersModHelper.isShaderPackInUse()) return;
        var pose=poses.last();
        if (MetalGeometry.simpleItem((SimpleBakedModel)model,writer,pose,light,overlay,
                BakedModelEncoder.shouldMultiplyAlpha(),((PoseAccess)(Object)pose).homelab$trustedNormals()))
            ci.cancel();
    }

    @Inject(method = "renderBakedItemQuads", at = @At("HEAD"), cancellable = true, require = 0)
    private void homelab$items(PoseStack.Pose pose, VertexBufferWriter writer,
                               List<BakedQuad> quads, ItemStack stack, int light, int overlay,
                               CallbackInfo ci) {
        if (HudBatch.enabled && MetalGeometry.enabled()
                && !ShadersModHelper.isShaderPackInUse()) {
            if (ClientRenderOptions.plainItems && MetalGeometry.plainItems(writer, pose, quads, light, overlay,
                    BakedModelEncoder.shouldMultiplyAlpha(), ((PoseAccess)(Object)pose).homelab$trustedNormals())) {
                ci.cancel();
                return;
            }
            if (!homelab$packedQuads(quads)) return;
            if (MetalGeometry.items(writer, pose, quads, itemColors, stack, light, overlay, BakedModelEncoder.shouldMultiplyAlpha(),
                                    ((PoseAccess)(Object)pose).homelab$trustedNormals())) {
                // Sodium uses these marks to keep visible animated textures ticking.
                for (int i = 0, size = quads.size(); i < size; i++) {
                    TextureAtlasSprite sprite = quads.get(i).getSprite();
                    if (sprite != null) SpriteUtil.INSTANCE.markSpriteActive(sprite);
                }
                ci.cancel();
            }
        }
    }

    // Validate the entire list before writing anything so mixed models are drawn once.
    @Unique
    private static boolean homelab$packedQuads(List<BakedQuad> quads) {
        int size = quads.size();
        if (size == 0) return false;
        for (int i = 0; i < size; i++) {
            BakedQuad quad = quads.get(i);
            if (quad.getClass() != BakedQuad.class || quad.getVertices().length != 32
                    || !(quad instanceof BakedQuadView)) return false;
        }
        return true;
    }
}
