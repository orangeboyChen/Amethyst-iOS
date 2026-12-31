package com.nowcent.homelab.minecraftclient.performance;

import java.util.IdentityHashMap;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.logistics.packagePort.frogport.FrogportBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.client.Minecraft;

// Render-thread only. Class membership can be cached, but controller
// status, active animations and tank dimensions are always read live.
public final class CompactMachines {
    private static final boolean enabled = HudBatch.enabled && !Boolean.getBoolean("homelab.disableMachineOcclusion");
    private static final IdentityHashMap<Class<?>,Boolean> types = new IdentityHashMap<>();
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static int queries, hidden, belts, ports, tanks;
    private CompactMachines() {}

    // Controllers render moving items along the entire belt, even if the
    // controller itself is completely hidden. Never cull them by anchor.
    public static float beltRadius(boolean controller) { return controller ? 0f : 1.5f; }

    public static boolean eligible(Class<?> type) {
        if (!enabled) return false;
        if (type == BeltBlockEntity.class || type == FrogportBlockEntity.class
                || type == FluidTankBlockEntity.class) return true;
        Boolean cached = types.get(type);
        if (cached != null) return cached;
        boolean compact = switch (type.getName()) {
            case "com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntity",
                 "com.simibubi.create.content.kinetics.simpleRelays.SimpleKineticBlockEntity",
                 "com.simibubi.create.content.kinetics.gearbox.GearboxBlockEntity",
                 "com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity",
                 "com.simibubi.create.content.kinetics.gauge.SpeedGaugeBlockEntity",
                 "com.simibubi.create.content.kinetics.gauge.StressGaugeBlockEntity",
                 "com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity",
                 "com.simibubi.create.content.kinetics.transmission.ClutchBlockEntity",
                 "com.simibubi.create.content.kinetics.transmission.GearshiftBlockEntity",
                 "com.simibubi.create.content.kinetics.transmission.sequencer.SequencedGearshiftBlockEntity",
                 "com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity",
                 "com.simibubi.create.content.kinetics.steamEngine.PoweredShaftBlockEntity",
                 "com.simibubi.create.content.fluids.pump.PumpBlockEntity",
                 "com.simibubi.create.content.fluids.pipes.valve.FluidValveBlockEntity" -> true;
            default -> false;
        };
        types.put(type,compact);
        return compact;
    }

    public static boolean occluded(BlockEntity be, float x, float y, float z) {
        boolean result;
        if (be.getClass() == BeltBlockEntity.class) {
            float radius = beltRadius(((BeltBlockEntity)be).isController());
            if (radius == 0f) return false;
            result = MetalOutput.hidden(x,y,z,radius);
            if (profile && result) belts++;
        } else if (be.getClass() == FrogportBlockEntity.class) {
            if (((FrogportBlockEntity)be).isAnimationInProgress()
                    || (Minecraft.getInstance().hitResult instanceof BlockHitResult hit
                        && be.getBlockPos().equals(hit.getBlockPos()))) return false;
            result = MetalOutput.hidden(x,y,z,2f);
            if (profile && result) ports++;
        } else if (be.getClass() == FluidTankBlockEntity.class) {
            FluidTankBlockEntity tank = (FluidTankBlockEntity)be;
            if (!tank.isController()) return false;
            int w = tank.getWidth(), h = tank.getHeight();
            if (w < 1 || w > 3 || h < 1 || h > 32) return false;
            // The controller sits at the minimum corner. Include the entire
            // fluid column plus boiler gauges protruding on any side.
            float dx = (w-1)*.5f, dy = (h-1)*.5f;
            result = MetalOutput.hidden(x+dx,y+dy,z+dx,Math.max(dx,dy)+2f);
            if (profile && result) tanks++;
        } else {
            result = MetalOutput.hidden(x,y,z,1.25f);
        }
        if (profile) {
            if (result) hidden++;
            if (++queries % 2000 == 0)
                System.err.println("[Compact] checked=" + queries + " hidden=" + hidden
                    + " belts=" + belts + " ports=" + ports + " tanks=" + tanks);
        }
        return result;
    }
}
