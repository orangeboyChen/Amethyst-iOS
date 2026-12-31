package com.nowcent.homelab.minecraftclient.performance.mixin;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap", remap = false)
public interface SkyColumnAccess {
    @Accessor("topSections") Long2IntOpenHashMap homelab$tops();
    @Accessor("currentLowestY") int homelab$lowest();
}
