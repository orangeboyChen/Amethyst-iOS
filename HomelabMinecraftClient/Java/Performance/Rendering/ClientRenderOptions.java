package com.nowcent.homelab.minecraftclient.performance;

// Render-thread controls for independent comparisons on Zero.
public final class ClientRenderOptions {
    public static final boolean fastMachines = !Boolean.getBoolean("homelab.disableMachineDispatch");
    public static final boolean plainItems = !Boolean.getBoolean("homelab.disablePlainItems");
    public static final boolean animalRig = !Boolean.getBoolean("homelab.disableAnimalRig");
    public static final boolean mobStep = !Boolean.getBoolean("homelab.disableMobStep");
    private ClientRenderOptions() {}
    public static final boolean dryEyes = !Boolean.getBoolean("homelab.disableDryEyes");
    public static final boolean contacts = Boolean.getBoolean("homelab.enableItemContacts");
    public static final boolean adaptive = !Boolean.getBoolean("homelab.fullBlockQueries");
}
