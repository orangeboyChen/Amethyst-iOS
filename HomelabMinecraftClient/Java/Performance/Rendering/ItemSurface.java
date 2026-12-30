package com.nowcent.homelab.minecraftclient.performance;

import com.nowcent.homelab.minecraftclient.performance.mixin.ItemTagAccess;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

// A successful intersection of the stationary item's feet and a static
// block shape. Do not retain a level, chunk, or mutable palette.
public final class ItemSurface {
    public final BlockState support;
    public final Optional<BlockPos> position;
    private final AABB bounds;
    public final ItemTagAccess holder;
    public Set<?> tags;
    public boolean vertical;

    public ItemSurface(BlockState state, Optional<BlockPos> pos, AABB box) {
        support = state;
        position = pos;
        bounds = box;
        holder = (Object)state.getBlock().builtInRegistryHolder() instanceof ItemTagAccess access ? access : null;
    }

    public boolean matches(BlockState state, BlockPos pos, AABB box) {
        return support == state && bounds == box && position.get().equals(pos);
    }

    // Client-thread only. The caller still reads each live state in the
    // original order. The movement predicate depends only on FIRE and LAVA.
    // Keep separate entries for the common air + supporting-machine pair.
    public static final class FireCheck {
        private static final FireCheck AIR = new FireCheck(), SOLID = new FireCheck();
        private BlockState state;
        private Predicate<BlockState> predicate;
        private ItemTagAccess holder;
        private Set<?> tags;
        private boolean result;

        public static boolean test(BlockState live, Predicate<BlockState> fire) {
            var entry = live == Blocks.AIR.defaultBlockState() ? AIR : SOLID;
            if (entry.state == live && entry.predicate == fire
                    && entry.holder.homelab$tagSnapshot() == entry.tags)
                return entry.result;
            if (live.getClass() != BlockState.class
                    || !((Object)live.getBlock().builtInRegistryHolder() instanceof ItemTagAccess holder))
                return fire.test(live);
            var tags = holder.homelab$tagSnapshot();
            boolean result = fire.test(live);
            if (tags != null) {
                entry.predicate = fire;
                entry.holder = holder;
                entry.tags = tags;
                entry.result = result;
                entry.state = live;
            }
            return result;
        }
    }
}
