package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.PoseStack;
import static java.lang.Float.floatToRawIntBits;

// Reusable render-thread staging for Create's four crossed chain quads.
// No world object or mutable pose survives the submission.
public final class ChainMesh {
    public final int[] vertices = new int[16*9];
    public final float[] state = new float[38];

    public ChainMesh() {
        // Create emits white vertices with a local +Y normal. Use the
        // machine writer's flat region for all 16 vertices, at unit gain.
        state[26] = state[31] = state[32] = state[33] = state[34] = state[35] = 1;
        state[36] = 1;
        state[37] = 0;
        for (int p=0; p<vertices.length; p+=9) {
            vertices[p+3] = -1;
            vertices[p+8] = 127 << 8;
        }
    }

    private void quad(int p, float x1, float z1, float x2, float z2, float u1, float u2) {
        int[] v = vertices;
        v[p] = v[p+9] = floatToRawIntBits(x1);
        v[p+2] = v[p+11] = floatToRawIntBits(z1);
        v[p+18] = v[p+27] = floatToRawIntBits(x2);
        v[p+20] = v[p+29] = floatToRawIntBits(z2);
        v[p+4] = v[p+13] = floatToRawIntBits(u2);
        v[p+22] = v[p+31] = floatToRawIntBits(u1);
    }

    public void prepare(PoseStack.Pose pose, float length, float ax, float az, float bx, float bz,
                        float cx, float cz, float dx, float dz, float u1, float u2,
                        float v1, float v2, int startLight, int endLight, boolean mip) {
        pose.pose().get(state);
        pose.normal().get(state,16);
        quad(0,ax,az,dx,dz,u1,u2);
        quad(36,dx,dz,ax,az,u1,u2);
        float offset = mip ? 0 : .1875f;
        quad(72,bx,bz,cx,cz,u1+offset,u2+offset);
        quad(108,cx,cz,bx,bz,u1+offset,u2+offset);
        int y = floatToRawIntBits(length), start = floatToRawIntBits(v2), end = floatToRawIntBits(v1);
        int[] v = vertices;
        for (int p=0; p<v.length; p+=36) {
            v[p+1] = v[p+28] = y;
            v[p+5] = v[p+32] = end;
            v[p+14] = v[p+23] = start;
            v[p+7] = v[p+34] = endLight;
            v[p+16] = v[p+25] = startLight;
        }
    }
}
