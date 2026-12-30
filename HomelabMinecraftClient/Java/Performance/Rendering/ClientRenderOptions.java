package com.nowcent.homelab.minecraftclient.performance;

// Render-thread controls for independent comparisons on Zero.
public final class ClientRenderOptions {
    private ClientRenderOptions() {}
    public static final boolean dryEyes = !Boolean.getBoolean("homelab.disableDryEyes");
    public static final boolean contacts = Boolean.getBoolean("homelab.enableItemContacts");
    public static final boolean adaptive = !Boolean.getBoolean("homelab.fullBlockQueries");
}
