package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.Palette;

// Immutable layout of a 16x16x16 section. Never cache the palette IDs,
// block states or fluid values. Both the words and palette remain live.
public final class EntityFastPalette<T> {
    public final Object source;
    private final long[] words;
    private final int bits, per;
    private final long mask;
    private final Palette<T> palette;

    private EntityFastPalette(Object source, BitStorage storage, Palette<T> palette) {
        this.source = source;
        words = storage.getRaw();
        bits = storage.getBits();
        per = bits == 0 ? 0 : 64 / bits;
        mask = (1L << bits) - 1L;
        this.palette = palette;
    }

    public static <T> EntityFastPalette<T> create(Object source, BitStorage storage, Palette<T> palette) {
        if ((storage.getClass() != SimpleBitStorage.class && storage.getClass() != ZeroBitStorage.class)
                || storage.getSize() != 4096) return null;
        return new EntityFastPalette<>(source, storage, palette);
    }

    // Caller validated index. Slots never straddle words, including 5, 6,
    // 7 and registry-sized layouts. Zero interprets the usual reciprocal
    // multiply and its helper calls. One ordinary integer division suffices.
    public T read(int index) {
        if (bits == 0) return palette.valueFor(0);
        int word = index / per;
        int shift = (index - word*per) * bits;
        return palette.valueFor((int)((words[word] >>> shift) & mask));
    }
}
