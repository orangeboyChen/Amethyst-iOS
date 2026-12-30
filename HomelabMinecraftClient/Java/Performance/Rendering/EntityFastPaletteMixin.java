package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.EntityFastPalette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = PalettedContainer.class, remap = false)
abstract class EntityFastPaletteMixin<T> implements com.nowcent.homelab.minecraftclient.performance.BiomeVolume.Palette {
    @Override
    public boolean homelab$uniform() {
        return getClass() == (Class<?>)PalettedContainer.class && data.palette().getSize() == 1;
    }

    @Shadow private volatile PalettedContainer.Data<T> data;
    @Shadow @Final private PalettedContainer.Strategy strategy;
    @Shadow protected abstract T get(int index);

    @Unique private static final boolean homelab$fastReads =
        System.getProperty("java.vm.name", "").contains("Zero")
        && !Boolean.getBoolean("homelab.disableFastPalette");
    @Unique private volatile EntityFastPalette<T> homelab$packed;

    // Leave the outer coordinate mapping, chunk routing and actual
    // BlockState.getFluidState dispatch untouched. Read the same volatile
    // data snapshot as vanilla, including on worker threads during resizes.
    @Redirect(method = "get(III)Ljava/lang/Object;", require = 1, allow = 1,
        at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/chunk/PalettedContainer;get(I)Ljava/lang/Object;"))
    private T homelab$readState(PalettedContainer<T> owner, int index) {
        if (!homelab$fastReads || index < 0 || index >= 4096) return get(index);
        var current = data;
        var view = homelab$packed;
        if (view == null || view.source != current) {
            // An owner never changes runtime class. Check only when
            // establishing a layout, avoiding a native call on every read.
            if (owner.getClass() != PalettedContainer.class
                    || strategy != PalettedContainer.Strategy.SECTION_STATES) return get(index);
            view = EntityFastPalette.create(current, current.storage(), current.palette());
            homelab$packed = view;
            if (view == null) return get(index);
        }
        return view.read(index);
    }
}
