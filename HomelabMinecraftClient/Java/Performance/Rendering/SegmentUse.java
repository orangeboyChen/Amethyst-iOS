package com.nowcent.homelab.minecraftclient.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.ByteBufferBuilderHolder", remap = false)
public interface SegmentUse {
    @Invoker("wasUsed") void homelab$touch();
}
