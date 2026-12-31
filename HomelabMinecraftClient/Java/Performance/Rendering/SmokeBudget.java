package com.nowcent.homelab.minecraftclient.performance;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.client.particle.Particle;

public final class SmokeBudget<T> {
    public static final int LIMIT = 12;
    public static final SmokeBudget<Particle> DISTANT = new SmokeBudget<>();
    public static final ThreadLocal<Object> SOURCE = new ThreadLocal<>();
    private static final boolean PROFILE = "1".equals(System.getenv("HOMELAB_PROFILE"));

    // Only particles admitted by the ordinary distant campfire emitter are
    // tracked. Engine eviction must not keep a particle or its world alive.
    private final WeakReference<?>[] live = new WeakReference<?>[LIMIT];
    private int admitted, dropped;

    public void clear() {
        Arrays.fill(live, null);
        admitted = dropped = 0;
    }

    @SuppressWarnings("unchecked")
    public boolean admit(T particle, Predicate<T> alive) {
        for (int i = 0; i < live.length; i++) {
            T old = live[i] == null ? null : (T)live[i].get();
            if (old != null && alive.test(old)) continue;
            live[i] = new WeakReference<>(particle);
            if (PROFILE) admitted++;
            return true;
        }
        if (PROFILE && (++dropped == 1 || dropped % 500 == 0))
            System.err.println("[Smoke] distant limit=" + LIMIT + " admitted=" + admitted + " dropped=" + dropped);
        return false;
    }
}
