package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = DataLayer.class, remap = false)
public interface LightBytesAccess {
    @Accessor("data") byte[] homelab$bytes();
    @Accessor("defaultValue") int homelab$default();
}
