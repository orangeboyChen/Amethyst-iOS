package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

// Only used at the two stock sky/fog call sites. Resolve actual colors via
// the live fetcher, including daylight, then blend in one native call.
public final class BiomeVolume {
    public interface Source { boolean homelab$usesLevel(ClientLevel level); }
    public interface Palette { boolean homelab$uniform(); }
    private static final MethodHandle sample = lookup();
    private static final boolean trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private final byte[] indices = new byte[216];
    private final double[] rgb = new double[648], result = new double[3];
    private boolean reported;

    private static MethodHandle lookup() {
        if (Boolean.getBoolean("homelab.disableBiomeColors")) return null;
        try {
            var bridge = ClassLoader.getSystemClassLoader().loadClass("BiomeCorner");
            return MethodHandles.publicLookup().findStatic(bridge, "sample",
                MethodType.methodType(boolean.class, double.class, double.class, double.class,
                    byte[].class, double[].class, int.class, double[].class));
        } catch (ReflectiveOperationException unavailable) { return null; }
    }

    Vec3 blend(ClientLevel level, Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        if (sample == null || level.getClass() != ClientLevel.class || !RenderSystem.isOnRenderThread()
                || level.effects().getClass() != DimensionSpecialEffects.OverworldEffects.class
                || level.getBiomeManager().getClass() != BiomeManager.class
                || !((Source)level.getBiomeManager()).homelab$usesLevel(level)) return null;
        int x0 = (int)Math.floor(pos.x)-2, y0 = (int)Math.floor(pos.y)-2, z0 = (int)Math.floor(pos.z)-2;
        int count = 0;
        // A volume touches at most nine chunks. Fetch each once, every
        // invocation, and never retain stale palettes across packet updates.
        for (int x=x0, xe; x<x0+6; x=xe) {
            xe = Math.min(x0+6, (x|3)+1);
            for (int z=z0, ze; z<z0+6; z=ze) {
                ze = Math.min(z0+6, (z|3)+1);
                var chunk = level.getChunk(x>>2, z>>2, ChunkStatus.BIOMES, false);
                if (chunk == null || chunk.getClass() != LevelChunk.class) return null;
                for (int y=y0, ye; y<y0+6; y=ye) {
                    ye = Math.min(y0+6, (y|3)+1);
                    int index = chunk.getSectionIndex(y<<2);
                    if (index < 0 || index >= chunk.getSections().length) return null;
                    var section = chunk.getSection(index);
                    if (section.getClass() != LevelChunkSection.class) return null;
                    if (section.getBiomes() instanceof Palette palette && palette.homelab$uniform()) {
                        put(count, fetcher.fetch(x,y,z));
                        for (int i=x; i<xe; ++i)
                            for (int j=y; j<ye; ++j) {
                                int base = (i-x0)*36 + (j-y0)*6;
                                Arrays.fill(indices, base+z-z0, base+ze-z0, (byte)count);
                            }
                        count++;
                    } else {
                        // Only reuse identical holders within this section.
                        Object last = null;
                        for (int i=x; i<xe; ++i)
                            for (int j=y; j<ye; ++j)
                                for (int k=z; k<ze; ++k) {
                                    var holder = section.getNoiseBiome(i&3,j&3,k&3);
                                    if (holder != last) {
                                        put(count++, fetcher.fetch(i,j,k));
                                        last = holder;
                                    }
                                    indices[(i-x0)*36 + (j-y0)*6 + k-z0] = (byte)(count-1);
                                }
                    }
                }
            }
        }
        try {
            if (!(boolean)sample.invokeExact(pos.x-(x0+2),pos.y-(y0+2),pos.z-(z0+2),
                                             indices,rgb,count,result)) return null;
        } catch (Throwable failure) {
            throw new IllegalStateException("Native biome color sampling failed", failure);
        }
        if (trace && !reported) {
            reported = true;
            System.err.println("[BiomeColors] native samples=216 live colors=" + count);
        }
        return new Vec3(result[0], result[1], result[2]);
    }

    private void put(int index, Vec3 color) {
        rgb[3*index] = color.x;
        rgb[3*index+1] = color.y;
        rgb[3*index+2] = color.z;
    }
}
