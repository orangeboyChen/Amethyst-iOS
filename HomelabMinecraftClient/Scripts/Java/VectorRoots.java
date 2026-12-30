package org.joml;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

// The game module cannot import the application class loader's unnamed module.
final class VectorRoots {
    private static final MethodHandle ROOT = lookup();

    private static MethodHandle lookup() {
        if (Boolean.getBoolean("homelab.disableVectorRoots")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("VectorMath");
            var root = MethodHandles.publicLookup().findStatic(bridge, "sqrt",
                MethodType.methodType(double.class, double.class));
            if ((double)root.invokeExact(4.0) != 2.0) return null;
            if ("1".equals(System.getenv("HOMELAB_PROFILE")))
                System.err.println("[VectorMath] native square root active");
            return root;
        } catch (Throwable unavailable) {
            if (unavailable instanceof Error error && !(error instanceof LinkageError)) throw error;
            return null;
        }
    }

    static double sqrt(double value) {
        // Preserve Java's native NaN conventions and gradual underflow for
        // subnormals even if the host has enabled flush-to-zero mode.
        if (ROOT == null || !(value >= Double.MIN_NORMAL)) return java.lang.Math.sqrt(value);
        try { return (double)ROOT.invokeExact(value); }
        catch (Throwable failure) {
            if (failure instanceof Error error) throw error;
            throw new IllegalStateException(failure);
        }
    }
}
