package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.StateLinks;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ForkJoinPool;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = StateDefinition.class, remap = false)
abstract class StateDefinitionMixin {
    @Unique private boolean homelab$populated;
    @Unique private boolean homelab$checked;

    // Vanilla finishes enumerating the Cartesian product before linking
    // neighbours. Every task reads the same complete index, writes only its
    // own state and joins before the constructor can publish the definition.
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/StateHolder;populateNeighbours(Ljava/util/Map;)V"),
        require = 1)
    private <S extends StateHolder<?, S>> void homelab$linkStates(StateHolder<?, S> state,
            Map<Map<Property<?>, Comparable<?>>, S> states) {
        if (homelab$populated) return;
        if (!homelab$checked) {
            homelab$checked = true;
            if (states.size() >= 8 && state.getClass() == BlockState.class &&
                states.getClass() == LinkedHashMap.class && StateLinks.link(states.values())) {
                homelab$populated = true;
                return;
            }
        }
        if (states.size() < 96 || state.getClass() != BlockState.class ||
            states.getClass() != LinkedHashMap.class || ForkJoinPool.getCommonPoolParallelism() < 2) {
            state.populateNeighbours(states);
            return;
        }
        states.values().parallelStream().forEach(item -> item.populateNeighbours(states));
        homelab$populated = true;
    }
}
