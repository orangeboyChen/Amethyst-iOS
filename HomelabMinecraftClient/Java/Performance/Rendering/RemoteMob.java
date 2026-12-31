package com.nowcent.homelab.minecraftclient.performance;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public interface RemoteMob {
    boolean homelab$advanceRemotePose();

    final class Step {
        private static final MethodHandle STEP = lookup();
        private static MethodHandle lookup() {
            try {
                Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("RemoteMotion");
                return MethodHandles.publicLookup().findStatic(bridge, "step",
                    MethodType.methodType(boolean.class, double[].class, int.class, int.class));
            } catch (ReflectiveOperationException unavailable) {
                return null;
            }
        }

        public static boolean advance(double[] pose, int steps, int headSteps) {
            if (STEP == null) return false;
            try {
                return (boolean)STEP.invokeExact(pose, steps, headSteps);
            } catch (Throwable error) {
                throw new IllegalStateException("Remote pose update failed", error);
            }
        }
    }
}
