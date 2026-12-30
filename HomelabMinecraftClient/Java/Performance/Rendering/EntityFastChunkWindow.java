package com.nowcent.homelab.minecraftclient.performance;

import java.util.Arrays;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

// Owner-thread, positive-only cache. Values are live chunks, never block,
// fluid, light or biome results. One 8x8 direct-mapped window per source.
public final class EntityFastChunkWindow<T> {
    public interface Owner {
        ChunkAccess homelab$lookupChunk(int x, int z, ChunkStatus status, boolean load);
        void homelab$forgetChunks();
    }

    private final Thread owner = Thread.currentThread();
    private final Object[] values = new Object[64];
    private final long[] keys = new long[64];
    private volatile boolean retired;
    private Object context;
    private int generation;

    public int begin(Object current) {
        if (Thread.currentThread() != owner || retired || current == null) return -1;
        if (context != current) {
            invalidate();
            context = current;
        }
        return generation;
    }

    public void invalidate() {
        if (Thread.currentThread() != owner) {
            retired = true;
            return;
        }
        Arrays.fill(values,null);
        generation = (generation+1) & Integer.MAX_VALUE;
    }

    @SuppressWarnings("unchecked")
    public T find(int x, int z) {
        int slot = (x&7) | ((z&7)<<3);
        return keys[slot] == (((long)x<<32) | (z&0xffffffffL)) ? (T)values[slot] : null;
    }

    public void put(int stamp, int x, int z, T chunk) {
        // A reentrant load/unload must never republish an older reference.
        if (stamp != generation || retired) return;
        int slot = (x&7) | ((z&7)<<3);
        keys[slot] = ((long)x<<32) | (z&0xffffffffL);
        values[slot] = chunk;
    }
}
