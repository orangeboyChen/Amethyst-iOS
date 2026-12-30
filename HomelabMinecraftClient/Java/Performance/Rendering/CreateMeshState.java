package com.nowcent.homelab.minecraftclient.performance;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// Render-thread scratch. MetalGeometry.machine copies this entire record into
// the current batch before returning. No template or pose is retained.
public final class CreateMeshState {
    // Bits 7-9 in the machine descriptor select the JOML affine fast path.
    // Keep unusual projections and fused JOML builds on Catnip's own path.
    private static final boolean nativePoses = !Boolean.getBoolean("homelab.disableNativePoses")
        && org.joml.Math.fma(1f+0x1p-13f, 1f-0x1p-13f, -1f) == 0;
    public static int mode(Matrix4f parent, Matrix4f local) {
        if (!nativePoses || parent.getClass() != Matrix4f.class || local.getClass() != Matrix4f.class) return 0;
        int a = parent.properties(), b = local.properties();
        if ((a & b & Matrix4f.PROPERTY_AFFINE) == 0) return 0;
        if ((a & Matrix4f.PROPERTY_IDENTITY) != 0) return 1;
        if ((b & Matrix4f.PROPERTY_IDENTITY) != 0) return 2;
        return (a & Matrix4f.PROPERTY_TRANSLATION) != 0 ? 3 : 4;
    }

    private final float[] state = new float[37 + 128];
    private final Vector3f[] previous = {new Vector3f(Float.NaN), new Vector3f(Float.NaN)};
    private final Vector3f normalized = new Vector3f();
    private int misses;

    public int normalizations() { return misses; }

    private static boolean same(float a, float b) {
        return a == b && (a != 0f || 1f/a == 1f/b);
    }

    // Match Matrix3f.equals(identity), including the sign of zero, without
    // converting eighteen floats to integer bits on every mechanical draw.
    public static boolean unit(Matrix3f m) {
        return m.getClass() == Matrix3f.class && m.m00 == 1 && m.m11 == 1 && m.m22 == 1
            && same(m.m01,0) && same(m.m02,0) && same(m.m10,0)
            && same(m.m12,0) && same(m.m20,0) && same(m.m21,0);
    }

    private void light(int index, Vector3f source) {
        Vector3f last = previous[index];
        // RenderSystem can mutate its vectors in place. Avoid identity keys
        // and the two interpreted normalize/sqrt calls on stable frames.
        if (same(last.x, source.x) && same(last.y, source.y) && same(last.z, source.z)) return;
        last.set(source);
        normalized.set(last).normalize();
        int base = 25 + index*3;
        state[base] = normalized.x;
        state[base+1] = normalized.y;
        state[base+2] = normalized.z;
        misses++;
    }

    public float[] prepare(Matrix4f model, Matrix3f normal, Vector3f[] lights,
                           float r, float g, float b, float a, boolean invert, int[] boundaries) {
        model.get(state);
        normal.get(state, 16);
        light(0, lights[0]);
        light(1, lights[1]);
        state[31] = r;
        state[32] = g;
        state[33] = b;
        state[34] = a;
        state[35] = invert ? -1 : 1;
        state[36] = boundaries.length;
        for (int i = 0; i < boundaries.length; i++) state[37+i] = boundaries[i];
        return state;
    }
}
