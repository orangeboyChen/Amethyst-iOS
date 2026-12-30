package com.nowcent.homelab.minecraftclient.performance.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "net.createmod.catnip.render.TemplateMesh", remap = false)
public interface TemplateMeshAccess {
    @Accessor("data") int[] homelab$vertices();
}
