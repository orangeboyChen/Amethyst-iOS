package com.nowcent.homelab.minecraftclient.performance;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

// Keep only numeric data. No world, buffer or renderer survives a reload here.
// Entries are populated by the actual Flywheel transform, including its pivot.
public final class KineticRotation {
    public static final int HIT = -2, BYPASS = -1;
    private final Matrix3f identity = new Matrix3f();
    private final Matrix3f[] normals = new Matrix3f[32];
    private final Matrix4f[] models = new Matrix4f[32];
    private final int[] angles = new int[32], directions = new int[32];

    public boolean identity(Matrix4f model, Matrix3f normal) {
        return (model.properties() & Matrix4f.PROPERTY_IDENTITY) != 0 && normal.equals(identity);
    }

    public int lookup(Matrix4f model, Matrix3f normal, float angle, int direction) {
        if (!identity(model, normal) || !Float.isFinite(angle)) return BYPASS;
        int bits = Float.floatToRawIntBits(angle);
        int slot = (bits ^ (bits >>> 9) ^ (bits >>> 17) ^ direction * 11) & 31;
        if (models[slot] != null && angles[slot] == bits && directions[slot] == direction) {
            model.set(models[slot]);
            normal.set(normals[slot]);
            return HIT;
        }
        return slot;
    }

    public void store(int slot, Matrix4f model, Matrix3f normal, float angle, int direction) {
        if (models[slot] == null) {
            models[slot] = new Matrix4f();
            normals[slot] = new Matrix3f();
        }
        models[slot].set(model);
        normals[slot].set(normal);
        angles[slot] = Float.floatToRawIntBits(angle);
        directions[slot] = direction;
    }
}
