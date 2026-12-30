package com.nowcent.homelab.minecraftclient.performance;

import java.util.LinkedHashMap;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

// Scoped to a single client packet listener. Position, progress and all
// other data still go through the mod's normal per-packet callbacks.
public final class ParcelCache {
    public static final ThreadLocal<ParcelCache> ACTIVE = new ThreadLocal<>();
    private static final boolean trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private final LinkedHashMap<CompoundTag,ItemStack> items = new LinkedHashMap<>(32,.75f,true);
    private HolderLookup.Provider owner;
    private int hits, misses;

    public Optional<ItemStack> read(HolderLookup.Provider registry, CompoundTag tag) {
        String id = tag.getString("id");
        if (!id.startsWith("create:cardboard_package_") && !(id.startsWith("create:rare_") && id.endsWith("_package")))
            return ItemStack.parse(registry,tag);
        if (owner != registry) {
            items.clear();
            owner = registry;
        }
        // Full NBT equality, including contents, destination and components.
        // Neither the saved key nor the stored stack escapes to the mod.
        ItemStack saved = items.get(tag);
        Optional<ItemStack> result;
        if (saved != null) {
            hits++;
            result = Optional.of(saved.copy());
        } else {
            misses++;
            result = ItemStack.parse(registry,tag);
            if (result.isPresent() && !result.get().isEmpty() && tag.sizeInBytes() <= 32768) {
                items.put(tag.copy(),result.get().copy());
                if (items.size() > 64) items.pollFirstEntry();
            }
        }
        if (trace && ((hits+misses)%100 == 0 || hits+misses == 10))
            System.err.println("[Parcels] hits=" + hits + " misses=" + misses);
        return result;
    }
}
