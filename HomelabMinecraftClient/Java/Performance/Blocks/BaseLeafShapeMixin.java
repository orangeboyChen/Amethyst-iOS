package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.LeafCache;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// In the pinned Ube's Delight build, only state properties and fixed shape
// tables contribute. Keep the superclass result separate from its overrides.
@Pseudo
@Mixin(remap = false, targets = {
    "com.chefmooon.ubesdelight.common.block.leaf_feast.base.BaseLeafFeastBlock"
})
abstract class BaseLeafShapeMixin {
    @Unique private final ConcurrentMap<BlockState, VoxelShape> homelab$BaseLeafShapes = new ConcurrentHashMap<>();

    @Inject(method = "getShape", at = @At("HEAD"), cancellable = true)
    private void homelab$lookupBaseLeaf(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context,
                                    CallbackInfoReturnable<VoxelShape> result) {
        VoxelShape shape = homelab$BaseLeafShapes.get(state);
        if (shape == null) {
            shape = LeafCache.lookup("BaseLeaf/", state);
            if (shape != null) homelab$BaseLeafShapes.putIfAbsent(state, shape);
        }
        if (shape != null) result.setReturnValue(shape);
    }

    @Inject(method = "getShape", at = @At("RETURN"))
    private void homelab$storeBaseLeaf(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context,
                                   CallbackInfoReturnable<VoxelShape> result) {
        if (homelab$BaseLeafShapes.putIfAbsent(state, result.getReturnValue()) == null)
            LeafCache.remember("BaseLeaf/", state, result.getReturnValue());
    }
}
