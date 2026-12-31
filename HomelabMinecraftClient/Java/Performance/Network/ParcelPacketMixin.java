package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.ParcelCache;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ClientPacketListener.class, remap = false)
abstract class ParcelPacketMixin {
    @Unique private static final boolean homelab$cache = HudBatch.enabled && !Boolean.getBoolean("homelab.disableParcelCache");
    @Unique private ParcelCache homelab$parcels;

    @WrapOperation(method = "lambda$handleBlockEntityData$5", require = 1, allow = 1,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntity;onDataPacket(Lnet/minecraft/network/Connection;Lnet/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket;Lnet/minecraft/core/HolderLookup$Provider;)V"))
    private void homelab$packet(BlockEntity entity, Connection connection, ClientboundBlockEntityDataPacket packet,
                                 HolderLookup.Provider registry, Operation<Void> original) {
        String type = entity.getClass().getName();
        if (!homelab$cache || !(type.equals("com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity")
                || type.equals("com.simibubi.create.content.logistics.packagePort.frogport.FrogportBlockEntity"))) {
            original.call(entity,connection,packet,registry);
            return;
        }
        if (homelab$parcels == null) homelab$parcels = new ParcelCache();
        ParcelCache previous = ParcelCache.ACTIVE.get();
        ParcelCache.ACTIVE.set(homelab$parcels);
        try { original.call(entity,connection,packet,registry); }
        finally {
            if (previous == null) ParcelCache.ACTIVE.remove();
            else ParcelCache.ACTIVE.set(previous);
        }
    }
}
