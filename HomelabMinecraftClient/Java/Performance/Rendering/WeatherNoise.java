package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;

// 1.21.1 resets the generator for each column each frame. Only the seed
// determines these five samples. Height, light, wind and weather stay live.
public final class WeatherNoise {
    private final Column[] slots = new Column[2048];

    public RandomSource forSeed(long seed) {
        int slot = (int)((seed * 0x9e3779b97f4a7c15L) >>> 53);
        Column column = slots[slot];
        if (column == null || column.key != seed) slots[slot] = column = new Column(seed);
        column.second = false;
        return column;
    }

    // Only used for the fixed renderSnowAndRain sequences. Rain consumes
    // one float. Snow consumes two (double, Gaussian) pairs in that order.
    private static final class Column extends LegacyRandomSource {
        final long key;
        final float rain;
        final double x, dx, z, dz;
        boolean second;

        Column(long seed) {
            super(seed);
            key = seed;
            var source = RandomSource.create(seed);
            rain = source.nextFloat();
            source.setSeed(seed);
            x = source.nextDouble();
            dx = source.nextGaussian();
            z = source.nextDouble();
            dz = source.nextGaussian();
        }

        @Override public float nextFloat() { return rain; }
        @Override public double nextDouble() { return second ? z : x; }
        @Override public double nextGaussian() {
            if (second) return dz;
            second = true;
            return dx;
        }
    }
}
