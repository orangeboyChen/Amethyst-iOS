package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

// This state belongs to the Minecraft render thread. Drop detail only when
// multiplayer is already behind. Do not throttle player, world or server ticks.
public final class MachineLoad {
    private MachineLoad() {}
    private static final boolean ticks = HudBatch.enabled && !Boolean.getBoolean("homelab.fullDistantTicks");
    private static final boolean panels = HudBatch.enabled && !Boolean.getBoolean("homelab.fullPanelDetail");
    private static final boolean trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static int pressure, frame, step, reduced, culled;
    private static ClientLevel active;
    private static Vec3 eye;

    public static void beginFrame() {
        frame++;
        step = 0;
        if (pressure > 0) pressure--;
    }

    public static void tick() {
        if (++step >= 3) pressure = 24;
    }

    public static void beginPass(ClientLevel level, Minecraft mc) {
        if (mc.hasSingleplayerServer() || mc.screen != null || mc.getOverlay() != null || mc.player == null
                || mc.getCameraEntity() != mc.player) {
            pressure = 0;
            return;
        }
        if (ticks && pressure > 0) {
            active = level;
            eye = mc.player.position();
        }
    }

    public static void endPass() { active = null; eye = null; }
    public static int frameId() { return frame; }
    public static boolean inPass() { return active != null; }

    // Explicit stock Create types only. No subtypes, transport vehicles,
    // sublevel coordinates, server-side calls or nonstandard tickers.
    public static boolean supported(String type) {
        return switch (type) {
            case "com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity",
                 "com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity",
                 "com.simibubi.create.content.fluids.tank.FluidTankBlockEntity",
                 "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity",
                 "com.simibubi.create.content.logistics.chute.ChuteBlockEntity",
                 "com.simibubi.create.content.logistics.packagePort.frogport.FrogportBlockEntity",
                 "com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntity",
                 "com.simibubi.create.content.kinetics.simpleRelays.SimpleKineticBlockEntity",
                 "com.simibubi.create.content.kinetics.gearbox.GearboxBlockEntity",
                 "com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity",
                 "com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity",
                 "com.simibubi.create.content.kinetics.belt.BeltBlockEntity" -> true;
            default -> false;
        };
    }

    public static boolean distant(BlockEntity entity) {
        if (entity.getLevel() != active || !Minecraft.getInstance().isSameThread()) return false;
        var pos = entity.getBlockPos();
        double distance2 = pos.distToCenterSqr(eye);
        if (!(distance2 > 144 && distance2 < 128*128)) return false;
        if (trace && ++reduced % 10000 == 0)
            System.err.println("[MachineLoad] coalesced=" + reduced + " panels=" + culled);
        return true;
    }

    public static boolean usePanelLod() { return panels && pressure > 0; }
    public static boolean reducePanel(double distance2) {
        if (!(distance2 > 16*16)) return false;
        if (trace && ++culled % 1000 == 0)
            System.err.println("[MachineLoad] panels=" + culled + " coalesced=" + reduced);
        return true;
    }
}
