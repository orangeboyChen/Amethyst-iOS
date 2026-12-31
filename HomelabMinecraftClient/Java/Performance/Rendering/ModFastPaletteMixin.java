package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.CollisionSection;
import com.nowcent.homelab.minecraftclient.performance.ModFastOutline;
import com.simibubi.create.foundation.block.IHaveBigOutline;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PalettedContainer.class, remap = false)
abstract class ModFastPaletteMixin<T> implements ModFastOutline {
    @Shadow private volatile PalettedContainer.Data<T> data;
    @Shadow @Final private PalettedContainer.Strategy strategy;
    @Unique private Palette<T> homelab$outlinePalette;
    @Unique private byte[] homelab$outlineFlags;
    @Unique private boolean homelab$hasOutlines;

    // Linear and hash palettes append IDs until resize. Packet reads can
    // replace IDs in-place even when palette identity and size are unchanged.
    @Inject(method = "read", at = @At("HEAD"), require = 1)
    private void homelab$resetOutline(CallbackInfo ci) {
        homelab$outlinePalette = null;
        homelab$outlineFlags = null;
    }

    @Override
    public boolean homelab$noOutline(int x, int y, int z) {
        var current = data;
        var storage = current.storage();
        var palette = current.palette();
        if (strategy != PalettedContainer.Strategy.SECTION_STATES || storage.getClass() != SimpleBitStorage.class
                || storage.getSize() != 4096 || (palette.getClass() != LinearPalette.class
                && palette.getClass() != HashMapPalette.class)) return false;
        int size = palette.getSize();
        if (size < 1 || size > 256) return false;
        if (palette != homelab$outlinePalette || size != homelab$outlineFlags.length) {
            byte[] flags = new byte[size];
            boolean found = false;
            for (int i = 0; i < size; i++) {
                if (!(palette.valueFor(i) instanceof BlockState state)) return false;
                if (state.getBlock() instanceof IHaveBigOutline) {
                    flags[i] = 1;
                    found = true;
                }
            }
            homelab$hasOutlines = found;
            homelab$outlineFlags = flags;
            homelab$outlinePalette = palette;
        }
        // Never cache occupied cells. Re-read live packed storage on every
        // query whenever the palette includes an oversized block.
        return !homelab$hasOutlines || ModFastOutline.clear(CollisionSection.FIRST,
            storage.getRaw(), storage.getBits(), homelab$outlineFlags, x, y, z);
    }
}
