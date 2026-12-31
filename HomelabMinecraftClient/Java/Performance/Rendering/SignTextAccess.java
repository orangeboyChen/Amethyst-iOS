package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SignText.class, remap = false)
public interface SignTextAccess {
    @Accessor("renderMessages") FormattedCharSequence[] homelab$lines();
    @Accessor("renderMessagedFiltered") boolean homelab$filtered();
}
