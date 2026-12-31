package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = LayerLightSectionStorage.class, remap = false)
public interface VisibleLightAccess {
    @Accessor("visibleSectionData") DataLayerStorageMap<?> homelab$visible();
}
