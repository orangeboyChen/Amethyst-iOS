package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.MachineVisibility;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelConnection;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelRenderer", remap = false)
abstract class PathVisibilityMixin {
    // Keep the baked board in terrain. Distant status overlays and links
    // return as soon as the camera approaches or the backlog clears.
    @Inject(method = "renderSafe(Lcom/simibubi/create/content/logistics/factoryBoard/FactoryPanelBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
        at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$panelDetail(FactoryPanelBlockEntity panel, float partial, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        if (panel.getClass() == FactoryPanelBlockEntity.class && MachineVisibility.coarsePanel(panel, pose))
            ci.cancel();
    }

    // Leave Create's cached connection and callbacks intact. Only replace
    // the local list iterated by this draw when the whole path is hidden.
    @ModifyExpressionValue(method = "renderPath", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/logistics/factoryBoard/FactoryPanelConnection;getPath(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lcom/simibubi/create/content/logistics/factoryBoard/FactoryPanelPosition;)Ljava/util/List;"))
    private static List<Direction> homelab$pathVisibility(List<Direction> path, FactoryPanelBehaviour panel,
                 FactoryPanelConnection connection, float partial, PoseStack pose,
                 MultiBufferSource buffers, int light, int overlay) {
        if (path.size() >= 2 && panel.blockEntity.getClass() == FactoryPanelBlockEntity.class
                && MachineVisibility.hidden(panel.blockEntity, pose, path.size())) return List.of();
        return path;
    }
}
