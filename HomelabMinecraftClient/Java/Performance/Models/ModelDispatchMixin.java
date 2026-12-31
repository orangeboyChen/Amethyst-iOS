package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.StateLocation;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ModelManager.class, remap = false)
abstract class ModelDispatchMixin {
    @Redirect(method = "lambda$loadModels$18", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/block/BlockModelShaper;stateToModelLocation(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/resources/model/ModelResourceLocation;"),
        require = 1, allow = 1)
    private static ModelResourceLocation homelab$reuseId(ResourceLocation id, BlockState state) {
        var pending = ((StateLocation)state).homelab$takeLocation();
        if (pending != null && pending.id().equals(id)) return pending;
        return BlockModelShaper.stateToModelLocation(id, state);
    }
}
