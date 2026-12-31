package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.ContainerSynchronizer;

// Only JEI's private recipe calculator uses this class. Its slot changes still
// run createResult and NeoForge's anvil hooks. Avoid diffing a dummy inventory
// against two sets of snapshots when neither has a consumer.
public final class RecipeAnvilMenu extends AnvilMenu {
    private boolean observed;

    public RecipeAnvilMenu(int id, Inventory inventory) {
        super(id, inventory);
    }

    @Override
    public void broadcastChanges() {
        if (observed) super.broadcastChanges();
    }

    // Restore both snapshots before a mod attaches an observer. Keep vanilla
    // behavior thereafter, even if that observer is later removed.
    private void enableBroadcasts() {
        if (!observed) {
            observed = true;
            super.broadcastChanges();
        }
    }

    @Override
    public void addSlotListener(ContainerListener listener) {
        enableBroadcasts();
        super.addSlotListener(listener);
    }

    @Override
    public void setSynchronizer(ContainerSynchronizer synchronizer) {
        enableBroadcasts();
        super.setSynchronizer(synchronizer);
    }
}
