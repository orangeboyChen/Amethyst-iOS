package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = BlockStateModelLoader.class, remap = false)
public interface BlockModelAccess {
    @Invoker("loadBlockStateDefinitions")
    void homelab$loadDefinition(ResourceLocation id, StateDefinition<Block, BlockState> definition);
    @Accessor("nextModelGroup") int homelab$nextGroup();
}
