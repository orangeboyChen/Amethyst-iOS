package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = VoxelShape.class, remap = false)
public interface ShapeGrid {
    @Accessor("shape") DiscreteVoxelShape homelab$grid();
}
