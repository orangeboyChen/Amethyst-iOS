package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.RotationPlan;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.CogWheelBlock;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = KineticBlockEntity.class, remap = false)
abstract class KineticPoseCacheMixin implements RotationPlan.Source {
    @Unique private RotationPlan homelab$plan;

    // Each block entity owns at most one plan. A replacement state or a
    // relocation invalidates it, without a world cache or unload listener.
    @Override
    public RotationPlan homelab$rotationPlan(BlockState state, BlockPos pos) {
        var plan = homelab$plan;
        if (plan != null && plan.state == state && plan.pos == pos) return plan;
        homelab$plan = null;
        if (pos.getClass() != BlockPos.class || state.getClass() != BlockState.class) return null;
        var entity = (KineticBlockEntity)(Object)this;
        Class<?> block = state.getBlock().getClass();
        if (entity.getClass() == CreativeMotorBlockEntity.class) {
            if (block != CreativeMotorBlock.class) return null;
        } else if (entity.getClass() != BracketedKineticBlockEntity.class ||
                (block != CogWheelBlock.class && block != ShaftBlock.class)) return null;
        var axis = KineticBlockEntityRenderer.getRotationAxisOf(entity);
        float offset = KineticBlockEntityRenderer.getRotationOffsetForPosition(entity, pos, axis);
        return homelab$plan = new RotationPlan(state, pos, axis, offset);
    }
}
