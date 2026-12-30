package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.StateLocation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

// Bridge the parallel state parser and the subsequent serial model dispatch.
// Retain only the immutable identifier, never a sprite, model or registry.
@Mixin(value = BlockState.class, remap = false)
abstract class StateLocationMixin implements StateLocation {
    @Unique private volatile ModelResourceLocation homelab$pending;
    @Override public void homelab$record(ModelResourceLocation location) { homelab$pending = location; }
    @Override public ModelResourceLocation homelab$takeLocation() {
        var result = homelab$pending;
        homelab$pending = null;
        return result;
    }
}
