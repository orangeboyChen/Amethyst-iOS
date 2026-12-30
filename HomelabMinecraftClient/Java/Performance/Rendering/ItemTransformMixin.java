package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.ItemTransformPlan;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemTransform.class, remap = false)
abstract class ItemTransformMixin {
    @Unique private ItemTransformPlan homelab$leftTransform, homelab$rightTransform;

    // Keep ClientHooks, model selection, item spin and bobbing live.
    // Do not share quaternions with a custom stack or background renderer.
    @Inject(method = "apply", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$apply(boolean left, PoseStack stack, CallbackInfo ci) {
        ItemTransform transform = (ItemTransform)(Object)this;
        if (!ClientRenderOptions.itemRotations || !HudBatch.enabled || transform == ItemTransform.NO_TRANSFORM
                || transform.getClass() != ItemTransform.class || stack.getClass() != PoseStack.class
                || !RenderSystem.isOnRenderThread()) return;
        ItemTransformPlan plan = left ? homelab$leftTransform : homelab$rightTransform;
        if (plan == null || !plan.matches(transform,left)) {
            plan = new ItemTransformPlan(transform,left);
            if (left) homelab$leftTransform = plan;
            else homelab$rightTransform = plan;
        }
        plan.apply(transform,stack);
        ci.cancel();
    }
}
