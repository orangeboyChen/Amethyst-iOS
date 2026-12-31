package com.nowcent.homelab.minecraftclient.performance;

import com.nowcent.homelab.minecraftclient.performance.mixin.LightBytesAccess;
import com.nowcent.homelab.minecraftclient.performance.mixin.SkyColumnAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;

// Render-thread only. Each light engine owns its table. A visible layer map
// is a copy-on-write snapshot; never read queued or updating light data.
public final class SectionLights {
    public interface Source { int homelab$sample(BlockPos pos); }
    private static final MethodHandle PACK = lookup();
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private final long[] keys = new long[16];
    private final byte[] visits = new byte[16];
    private final int[][] values = new int[16][];
    private DataLayerStorageMap<?> sky, block;
    private int hits, builds;

    private static MethodHandle lookup() {
        if (!HudBatch.enabled || Boolean.getBoolean("homelab.disableSectionLights")) return null;
        try {
            var bridge = ClassLoader.getSystemClassLoader().loadClass("LightGrid");
            return MethodHandles.publicLookup().findStatic(bridge, "section",
                MethodType.methodType(boolean.class, byte[].class, int.class, byte[].class, int.class, int[].class));
        } catch (ReflectiveOperationException absent) { return null; }
    }

    public static boolean enabled() { return PACK != null; }

    public int sample(DataLayerStorageMap<?> sun, DataLayerStorageMap<?> lamps, BlockPos pos) {
        if (sun != sky || lamps != block) {
            sky = sun;
            block = lamps;
            java.util.Arrays.fill(visits, (byte)0);
        }
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        int slot = ((x >> 4)*5 + (z >> 4)*3 + (y >> 4)) & 15;
        long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        if (visits[slot] == 0 || keys[slot] != key) {
            keys[slot] = key;
            visits[slot] = 1;
            return -1;
        }
        if (visits[slot] < 0) return -1;
        if (visits[slot] == 1) {
            visits[slot] = -1;
            if (!prepare(key, slot)) return -1;
            visits[slot] = 2;
            if (profile) builds++;
        }
        if (profile && ++hits % 25000 == 0)
            System.err.println("[LightGrid] section hits=" + hits + " builds=" + builds);
        return values[slot][((y & 15)<<8) | ((z & 15)<<4) | (x & 15)];
    }

    private boolean prepare(long key, int slot) {
        if (!(sky instanceof SkyColumnAccess) || block == null) return false;
        var column = (SkyColumnAccess)sky;
        int top = column.homelab$tops().get(SectionPos.getZeroNode(key));
        // Missing sky layers can inherit from a different Y. Leave that
        // search and the special above-column rule to the stock engine.
        if (top == column.homelab$lowest() || SectionPos.y(key) >= top) return false;
        DataLayer s = sky.getLayer(key), b = block.getLayer(key);
        if (s == null || s.getClass() != DataLayer.class || b == null || b.getClass() != DataLayer.class) return false;
        var a = (LightBytesAccess)s;
        var d = (LightBytesAccess)b;
        if (values[slot] == null) values[slot] = new int[4096];
        try {
            return (boolean)PACK.invokeExact(a.homelab$bytes(), a.homelab$default(),
                d.homelab$bytes(), d.homelab$default(), values[slot]);
        } catch (Throwable error) { throw new IllegalStateException("Section light packing failed", error); }
    }
}
