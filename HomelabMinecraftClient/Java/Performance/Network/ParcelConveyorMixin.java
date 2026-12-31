package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ParcelCache;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorPackage", remap = false)
abstract class ParcelConveyorMixin {
    @Redirect(method = "read", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;parseOptional(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack homelab$package(HolderLookup.Provider registry, CompoundTag tag) {
        ParcelCache cache = ParcelCache.ACTIVE.get();
        return cache == null || tag.isEmpty() ? ItemStack.parseOptional(registry,tag)
                : cache.read(registry,tag).orElse(ItemStack.EMPTY);
    }
}
