package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.MachineVisibility;
import com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity;
import com.simibubi.create.content.fluids.pipes.TransparentStraightPipeRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.pipes.TransparentStraightPipeRenderer", remap = false)
abstract class PipeVisibilityMixin {
    // Skip only the local stream geometry. Pipe simulation and neighboring
    // blocks are never suppressed, including on catch-up ticks.
    @Inject(method = "renderSafe(Lcom/simibubi/create/content/fluids/pipes/StraightPipeBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$pipe(StraightPipeBlockEntity pipe, float partial, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        if (getClass() == (Class<?>)TransparentStraightPipeRenderer.class &&
            pipe.getClass() == StraightPipeBlockEntity.class && MachineVisibility.hidden(pipe,pose,0)) ci.cancel();
    }
}
