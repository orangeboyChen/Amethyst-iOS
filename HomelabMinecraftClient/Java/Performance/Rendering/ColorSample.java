package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;

public final class ColorSample {
    // Never hold a reference to a disconnected world from the static fog renderer.
    private java.lang.ref.WeakReference<ClientLevel> world = new java.lang.ref.WeakReference<>(null);
    private long tick;
    private Vec3 position;
    private Vec3 value;
    private final BiomeVolume volume = new BiomeVolume();

    public Vec3 sample(Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return CubicSampler.gaussianSampleVec3(pos, fetcher);
        long now = level.getGameTime();
        if (!HudBatch.enabled) return CubicSampler.gaussianSampleVec3(pos, fetcher);
        if (world.get() != level) {
            world = new java.lang.ref.WeakReference<>(level);
            position = null;
        }
        if (tick != now || !pos.equals(position)) {
            value = volume.blend(level, pos, fetcher);
            if (value == null) value = CubicSampler.gaussianSampleVec3(pos, fetcher);
            position = pos;
            tick = now;
        }
        return value;
    }
}
