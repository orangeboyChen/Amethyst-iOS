package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = LightEngine.class, remap = false)
public interface LightStorageAccess {
    @Accessor("storage") LayerLightSectionStorage<?> homelab$storage();
}
