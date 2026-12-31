package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.List;
import net.minecraft.util.ClassInstanceMultiMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ClassInstanceMultiMap.class, remap = false)
public interface EntityListAccess<T> {
    @Accessor("allInstances") List<T> homelab$entries();
}
