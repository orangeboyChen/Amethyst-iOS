package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.world.phys.shapes.Shapes;
import com.nowcent.homelab.minecraftclient.performance.ShapeSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache", remap = false)
abstract class BlockCacheMixin {
    @Shadow @Final private boolean[] faceSturdy;
    @Shadow @Final private static Direction[] DIRECTIONS;
    @Unique private static final Direction[] homelab$noFaces = new Direction[0];

    // Redirect just the final traversal, after vanilla allocates faceSturdy.
    // Resolve the shape again on every registry or tag rebuild. Custom shapes
    // and nonstandard support types keep the original traversal.
    @Redirect(method = "<init>", at = @At(value = "FIELD", ordinal = 3, target =
        "Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase$Cache;DIRECTIONS:[Lnet/minecraft/core/Direction;"),
        require = 1, allow = 1)
    private Direction[] homelab$reuseSupport(BlockState state) {
        if (faceSturdy.length != 18) return DIRECTIONS;
        VoxelShape shape = state.getBlockSupportShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.getClass() != CubeVoxelShape.class && shape.getClass() != ArrayVoxelShape.class)
            return DIRECTIONS;
        ((ShapeSupport)shape).homelab$copySupport(state, faceSturdy);
        return homelab$noFaces;
    }

    @Shadow @Final protected VoxelShape collisionShape;

    // Both queries are pure functions of the current shape in the 1.21.1
    // cache constructor. Never memoize a mod-defined VoxelShape subclass.
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/phys/shapes/Shapes;getFaceShape(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;"),
        require = 1, allow = 1)
    private VoxelShape homelab$face(VoxelShape shape, Direction direction) {
        if (shape == Shapes.block() || shape == Shapes.empty()) return shape;
        if (shape.getClass() == CubeVoxelShape.class || shape.getClass() == ArrayVoxelShape.class)
            return ((ShapeSupport)shape).homelab$occlusionFace(direction);
        return Shapes.getFaceShape(shape, direction);
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target =
        "Ljava/util/stream/Stream;anyMatch(Ljava/util/function/Predicate;)Z"),
        require = 1, allow = 1)
    private boolean homelab$large(Stream<Direction.Axis> axes, Predicate<Direction.Axis> outside) {
        if (collisionShape.getClass() == CubeVoxelShape.class || collisionShape.getClass() == ArrayVoxelShape.class)
            return ((ShapeSupport)collisionShape).homelab$largeCollisionShape(axes, outside);
        return axes.anyMatch(outside);
    }
}
