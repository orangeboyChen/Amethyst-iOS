package com.nowcent.homelab.minecraftclient.performance;

// Render-thread controls for independent comparisons on Zero.
public final class ClientRenderOptions {
    public static final boolean fastMachines = !Boolean.getBoolean("homelab.disableMachineDispatch");
    public static final boolean plainItems = !Boolean.getBoolean("homelab.disablePlainItems");
    public static final boolean animalRig = !Boolean.getBoolean("homelab.disableAnimalRig");
    public static final boolean mobStep = !Boolean.getBoolean("homelab.disableMobStep");
    public static final boolean irisLayers = !Boolean.getBoolean("homelab.disableIrisLayers");
    public static final boolean driveLight = !Boolean.getBoolean("homelab.disableDriveLight");
    public static final boolean machineRuns = !Boolean.getBoolean("homelab.disableMachineRuns");
    public static final boolean entityQueries = !Boolean.getBoolean("homelab.disableEntityQueries");
    public static final boolean animalTemplates = !Boolean.getBoolean("homelab.disableAnimalTemplates");
    public static final boolean residentMeshes = !Boolean.getBoolean("homelab.disableResidentMeshes");
    public static final boolean dryFootprints = !Boolean.getBoolean("homelab.disableDryFootprints");
    public static final boolean rotationPlans = !Boolean.getBoolean("homelab.disableRotationPlans");
    public static final boolean machineSections = !Boolean.getBoolean("homelab.disableMachineSections");
    public static final boolean itemMotion = !Boolean.getBoolean("homelab.disableItemMotion");
    public static final boolean mobWork = !Boolean.getBoolean("homelab.disableMobWork");
    public static final boolean atlasWork = !Boolean.getBoolean("homelab.disableAtlasWork");
    public static final boolean drawReuse = !Boolean.getBoolean("homelab.disableDrawReuse");
    public static final boolean liveChunks = !Boolean.getBoolean("homelab.disableLiveChunks");
    public static final boolean uniformStream = !Boolean.getBoolean("homelab.disableUniformStream");
    public static final boolean itemRotations = !Boolean.getBoolean("homelab.disableItemRotations");
    private ClientRenderOptions() {}
    public static final boolean dryEyes = !Boolean.getBoolean("homelab.disableDryEyes");
    public static final boolean contacts = Boolean.getBoolean("homelab.enableItemContacts");
    public static final boolean adaptive = !Boolean.getBoolean("homelab.fullBlockQueries");
}
