package com.nowcent.homelab.minecraftclient.performance;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public interface CollisionSection {
    MethodHandle FIRST = lookup("first", MethodType.methodType(int.class, long[].class,
        int.class, byte[].class, int.class, int.class, int.class, int.class, int.class, int.class, int.class));
    MethodHandle FLOOR = lookup("floor", MethodType.methodType(boolean.class, long[].class,
        int.class, byte[].class, int.class, int.class, int.class, int.class, int.class));
    MethodHandle DRY = lookup("dry", MethodType.methodType(boolean.class, long[].class,
        int.class, byte[].class, int.class, int.class, int.class, int.class, int.class, int.class));

    private static MethodHandle lookup(String name, MethodType type) {
        if (!HudBatch.enabled || Boolean.getBoolean("homelab.disableCollisionScan")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("CollisionScan");
            return MethodHandles.publicLookup().findStatic(bridge, name, type);
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    int homelab$first(int x, int y, int z, int w, int h, int d, int start, boolean suffocation);
    boolean homelab$floor(int x, int y, int z, int w, int d);
    boolean homelab$dry(int x, int y, int z, int w, int h, int d);
}
