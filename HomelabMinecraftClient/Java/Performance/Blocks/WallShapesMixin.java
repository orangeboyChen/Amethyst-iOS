package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.collect.ImmutableMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = WallBlock.class, remap = false)
abstract class WallShapesMixin {
    // The vanilla builder unions the same boxes for every wall material.
    // Share only the geometry. Each wall still owns a fresh map keyed by
    // its own block states, including both waterlogged variants.
    @Unique private static final Map<List<Float>, Map<Map<Property<?>, Comparable<?>>, VoxelShape>>
        homelab$walls = new ConcurrentHashMap<>();

    @Shadow private Map<BlockState, VoxelShape> makeShapes(float a, float b, float c,
            float d, float e, float f) { throw new AssertionError(); }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/block/WallBlock;makeShapes(FFFFFF)Ljava/util/Map;"),
        require = 2, allow = 2)
    private Map<BlockState, VoxelShape> homelab$geometry(WallBlock wall, float a, float b, float c,
            float d, float e, float f) {
        if (wall.getClass() != WallBlock.class || Boolean.getBoolean("homelab.disableWallCache"))
            return makeShapes(a, b, c, d, e, f);
        var dimensions = List.of(a, b, c, d, e, f);
        var template = homelab$walls.get(dimensions);
        if (template == null) {
            var result = makeShapes(a, b, c, d, e, f);
            var shapes = new HashMap<Map<Property<?>, Comparable<?>>, VoxelShape>();
            for (var entry : result.entrySet())
                shapes.put(entry.getKey().getValues(), entry.getValue());
            if (shapes.size() == result.size()) homelab$walls.putIfAbsent(dimensions, shapes);
            return result;
        }
        var states = wall.getStateDefinition().getPossibleStates();
        if (states.size() != template.size()) return makeShapes(a, b, c, d, e, f);
        var result = ImmutableMap.<BlockState, VoxelShape>builderWithExpectedSize(template.size());
        for (var state : states) {
            var shape = template.get(state.getValues());
            if (shape == null) return makeShapes(a, b, c, d, e, f);
            result.put(state, shape);
        }
        var reused = result.build();
        if (Boolean.getBoolean("homelab.verifyWalls")) {
            var reference = makeShapes(a, b, c, d, e, f);
            for (var state : states) {
                if (!reference.get(state).toAabbs().equals(reused.get(state).toAabbs()))
                    throw new AssertionError("Wall geometry mismatch");
            }
            System.err.println("[HOMELAB] verified wall states=" + states.size());
        }
        return reused;
    }
}
