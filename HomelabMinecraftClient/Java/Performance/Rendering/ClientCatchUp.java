package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

public final class ClientCatchUp {
    private static final boolean enabled = System.getProperty("java.vm.name", "").contains("Zero")
        && !Boolean.getBoolean("homelab.fullDistantTicks");
    // Only accessed by the client loop. Never cap the player's tick rate.
    private static int steps;

    public static void beginFrame() { steps = 0; MachineLoad.beginFrame(); }
    public static void beforeTick() { steps++; MachineLoad.tick(); }
    public static boolean extraStep() { return enabled && steps > 1; }

    public static boolean coalesce(Entity entity) {
        if (!extraStep() || !(entity instanceof Mob || entity.getClass() == ItemEntity.class)) return false;
        Minecraft client = Minecraft.getInstance();
        if (client.hasSingleplayerServer() || client.player == null || client.getCameraEntity() != client.player
                || entity.distanceToSqr(client.player) <= 16 * 16 || entity.isVehicle() || entity.isPassenger()
                || !entity.isAlive() || entity.isOnFire()) return false;
        if (entity instanceof ItemEntity)
            return entity.onGround() && entity.getDeltaMovement().lengthSqr() < 1e-6;
        Mob mob = (Mob)entity;
        // Run normal mod callbacks on the first step. During a backlog, keep
        // server interpolation progressing without repeating the full mob AI.
        return mob.getClass().getName().startsWith("net.minecraft.world.entity.")
            && !mob.isLeashed() && !mob.isControlledByLocalInstance()
            && mob.hurtTime == 0 && ((RemoteMob)mob).homelab$advanceRemotePose();
    }
}
