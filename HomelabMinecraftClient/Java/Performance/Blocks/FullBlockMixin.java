package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.cache.LoadingCache;
import com.nowcent.homelab.minecraftclient.performance.ShapeSupport;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Block.class, remap = false)
abstract class FullBlockMixin {
    // Keep vanilla's computation on the first query and on custom shapes.
    // Most cache rebuilds revisit the same small set of immutable shapes.
    @Redirect(method = "isShapeFullBlock", at = @At(value = "INVOKE", target =
        "Lcom/google/common/cache/LoadingCache;getUnchecked(Ljava/lang/Object;)Ljava/lang/Object;"),
        require = 1, allow = 1)
    private static Object homelab$full(LoadingCache<VoxelShape, Boolean> cache, Object key) {
        if (key.getClass() == CubeVoxelShape.class || key.getClass() == ArrayVoxelShape.class)
            return ((ShapeSupport)key).homelab$fullBlock(cache);
        return cache.getUnchecked((VoxelShape)key);
    }
}
