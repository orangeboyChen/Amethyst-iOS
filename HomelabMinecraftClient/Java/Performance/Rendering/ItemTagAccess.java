package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.Set;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// bindTags installs a new immutable Set. Identity, rather than a frame
// number, therefore also guards reloads that occur between two moves.
@Mixin(value = Holder.Reference.class, remap = false)
public interface ItemTagAccess {
    @Accessor("tags") Set<?> homelab$tagSnapshot();
}
