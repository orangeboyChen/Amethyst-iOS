package com.nowcent.homelab.minecraftclient.performance;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public interface CollisionSection {
    // Cache coordinates only. Never keep a chunk, palette or water result
    // across ticks. A sub-box can reuse the same conservative dry scan.
    final class DryFootprint {
        public int x, y, z, width, height, depth;
        public void set(int x, int y, int z, int w, int h, int d) {
            this.x=x; this.y=y; this.z=z; width=w; height=h; depth=d;
        }
        public boolean covers(net.minecraft.world.phys.AABB box) {
            return box.minX+.001 >= x && box.minY+.001 >= y && box.minZ+.001 >= z
                && box.maxX-.001 <= x+width && box.maxY-.001 <= y+height && box.maxZ-.001 <= z+depth
                && box.maxX-box.minX > .002 && box.maxY-box.minY > .002 && box.maxZ-box.minZ > .002;
        }
    }

    MethodHandle FIRST = lookup("first", MethodType.methodType(int.class, long[].class,
        int.class, byte[].class, int.class, int.class, int.class, int.class, int.class, int.class, int.class));
    MethodHandle CONTACT = lookup("contact", MethodType.methodType(int.class, long[].class,
        int.class, long[].class, int.class, int.class, int.class, int.class, int.class, int.class,
        double.class, double.class, double.class));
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
    int homelab$contact(int x, int y, int z, int w, int h, int d, double left, double feet, double back);
    boolean homelab$floor(int x, int y, int z, int w, int d);
    boolean homelab$dry(int x, int y, int z, int w, int h, int d);
}
