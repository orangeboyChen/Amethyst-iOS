package com.nowcent.homelab.minecraftclient.performance;

// A missed opportunity only costs a draw. Never infer that an untested
// object is hidden. Continue probing across frames, including after turns.
public final class DepthBudget {
    private int visible, skip, phase = 1;

    public boolean probe() {
        if (skip == 0) return true;
        --skip;
        return false;
    }

    public void record(boolean hidden) {
        if (hidden) {
            visible = skip = 0;
        } else if (visible >= 48 || ++visible == 48) {
            // Vary the stride so a fixed draw order cannot lock onto one set.
            phase = phase * 1664525 + 1013904223;
            skip = 8 + (phase >>> 28);
        }
    }
}
