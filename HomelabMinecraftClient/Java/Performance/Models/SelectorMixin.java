package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.function.Predicate;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Selector.class, remap = false)
abstract class SelectorMixin {
    @Unique private StateDefinition<Block, BlockState> homelab$definition;
    @Unique private Predicate<BlockState> homelab$predicate;

    // A selector belongs to one loaded model. Resource reloads create new
    // selectors, and a different state definition requires a new predicate.
    @Redirect(method = "getPredicate", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/block/model/multipart/Condition;getPredicate(Lnet/minecraft/world/level/block/state/StateDefinition;)Ljava/util/function/Predicate;"),
        require = 1)
    private synchronized Predicate<BlockState> homelab$compile(Condition condition, StateDefinition<Block, BlockState> definition) {
        if (homelab$definition != definition || homelab$predicate == null) {
            homelab$predicate = condition.getPredicate(definition);
            homelab$definition = definition;
        }
        return homelab$predicate;
    }
}
