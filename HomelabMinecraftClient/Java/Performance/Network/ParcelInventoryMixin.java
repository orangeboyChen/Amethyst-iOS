package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ParcelCache;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ItemStackHandler.class, remap = false)
abstract class ParcelInventoryMixin {
    @Redirect(method = "deserializeNBT(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)V",
        require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;parse(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/Tag;)Ljava/util/Optional;"))
    private Optional<ItemStack> homelab$inventory(HolderLookup.Provider registry, Tag tag) {
        ParcelCache cache = ParcelCache.ACTIVE.get();
        return cache != null && tag instanceof CompoundTag compound
                && getClass().getName().equals("com.simibubi.create.foundation.item.SmartInventory$SyncedStackHandler")
                ? cache.read(registry,compound) : ItemStack.parse(registry,tag);
    }
}
