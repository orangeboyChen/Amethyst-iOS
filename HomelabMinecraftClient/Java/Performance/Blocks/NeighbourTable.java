package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.collect.Table;
import net.minecraft.world.level.block.state.StateHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = StateHolder.class, remap = false)
public interface NeighbourTable {
    @Accessor("neighbours") Table<?, ?, ?> homelab$neighbours();
    @Accessor("neighbours") void homelab$neighbours(Table<?, ?, ?> table);
}
