package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.world.phys.shapes.Shapes;
import com.nowcent.homelab.minecraftclient.performance.ShapeSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.SupportType;
import com.google.common.cache.LoadingCache;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = VoxelShape.class, remap = false)
abstract class ShapeSupportMixin implements ShapeSupport {
    @Unique private volatile boolean[] homelab$supportTable;

    @Unique private volatile Boolean homelab$full;

    @Override
    public Boolean homelab$fullBlock(LoadingCache<VoxelShape, Boolean> cache) {
        Boolean result = homelab$full;
        if (result == null) {
            result = cache.getUnchecked((VoxelShape)(Object)this);
            homelab$full = result;
        }
        return result;
    }

    @Override
    public void homelab$copySupport(BlockState state, boolean[] destination) {
        boolean[] table = homelab$supportTable;
        if (table == null) {
            // Match Cache.getFaceSupportIndex. Publish only a complete, private
            // snapshot so a parallel cache rebuild cannot observe partial data.
            table = new boolean[destination.length];
            SupportType[] types = SupportType.values();
            for (Direction face : Direction.values()) {
                for (SupportType type : types) {
                    table[face.ordinal() * types.length + type.ordinal()] =
                        type.isSupporting(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, face);
                }
            }
            homelab$supportTable = table;
        }
        System.arraycopy(table, 0, destination, 0, destination.length);
    }

    @Unique private volatile VoxelShape[] homelab$occlusion;
    @Unique private volatile Boolean homelab$large;

    @Override
    public VoxelShape homelab$occlusionFace(Direction direction) {
        VoxelShape[] faces = homelab$occlusion;
        if (faces == null) {
            Direction[] directions = Direction.values();
            faces = new VoxelShape[directions.length];
            for (Direction face : directions)
                faces[face.ordinal()] = Shapes.getFaceShape((VoxelShape)(Object)this, face);
            homelab$occlusion = faces;
        }
        return faces[direction.ordinal()];
    }

    @Override
    public boolean homelab$largeCollisionShape(Stream<Direction.Axis> axes, Predicate<Direction.Axis> outside) {
        Boolean result = homelab$large;
        if (result == null) {
            result = axes.anyMatch(outside);
            homelab$large = result;
        }
        return result;
    }
}
