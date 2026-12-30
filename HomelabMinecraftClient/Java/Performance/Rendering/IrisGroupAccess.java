package com.nowcent.homelab.minecraftclient.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager", remap = false)
public interface IrisGroupAccess {
    @Accessor("inGroup") boolean homelab$inGroup();
}
