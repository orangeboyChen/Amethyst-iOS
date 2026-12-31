package com.nowcent.homelab.minecraftclient.performance;

import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.Direction;
import com.google.common.cache.LoadingCache;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public interface ShapeSupport {
    Boolean homelab$fullBlock(LoadingCache<VoxelShape, Boolean> cache);
    void homelab$copySupport(BlockState state, boolean[] destination);

    VoxelShape homelab$occlusionFace(Direction direction);
    boolean homelab$largeCollisionShape(Stream<Direction.Axis> axes, Predicate<Direction.Axis> outside);
}
