package com.nowcent.homelab.minecraftclient.performance;

// Render-thread controls for independent comparisons on Zero.
public final class ClientRenderOptions {
    private ClientRenderOptions() {}
    public static final boolean adaptive = !Boolean.getBoolean("homelab.fullBlockQueries");
}
