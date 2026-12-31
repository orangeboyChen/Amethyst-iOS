package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.core.Cursor3D;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = Cursor3D.class, remap = false)
public interface CollisionCursor {
    @Accessor("originX") int homelab$x();
    @Accessor("originY") int homelab$y();
    @Accessor("originZ") int homelab$z();
    @Accessor("width") int homelab$width();
    @Accessor("height") int homelab$height();
    @Accessor("depth") int homelab$depth();
    @Accessor("index") int homelab$index();
    @Accessor("index") void homelab$index(int index);
}
