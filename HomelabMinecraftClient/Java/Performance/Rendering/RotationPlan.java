package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Only inputs to the stock axis and position-dependent phase. The moving
// angle still uses the current render clock and shaft speed on every draw.
public final class RotationPlan {
    public interface Source {
        RotationPlan homelab$rotationPlan(BlockState state, BlockPos pos);
    }

    public final BlockState state;
    public final BlockPos pos;
    public final Direction.Axis axis;
    public final float offset;

    public RotationPlan(BlockState state, BlockPos pos, Direction.Axis axis, float offset) {
        this.state = state;
        this.pos = pos;
        this.axis = axis;
        this.offset = offset;
    }
}
