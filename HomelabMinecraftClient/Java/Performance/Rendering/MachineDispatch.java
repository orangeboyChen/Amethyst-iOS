package com.nowcent.homelab.minecraftclient.performance;

import net.createmod.catnip.platform.CatnipServices;
import net.createmod.catnip.platform.NeoForgePlatformHelper;

// In this Catnip build the client-only executor synchronously calls
// supplier.get().run(). The distribution and the platform are immutable.
public final class MachineDispatch {
    private MachineDispatch() {}
    private static final boolean enabled = HudBatch.enabled && !Boolean.getBoolean("homelab.disableMachineDispatch")
        && CatnipServices.PLATFORM.getClass() == NeoForgePlatformHelper.class
        && CatnipServices.PLATFORM.getEnv().isClient();
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static int particles, audio;

    public static boolean direct(boolean sound) {
        if (!enabled || !PipeRange.CLIENT.active()) return false;
        if (profile) {
            if (sound) audio++;
            else particles++;
            if ((audio + particles) % 20000 == 0)
                System.err.println("[Create] direct audio=" + audio + " particles=" + particles);
        }
        return true;
    }
}
