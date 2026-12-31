package com.nowcent.homelab.minecraftclient.performance;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

// Sodium applies the same rotation to both matrices. Share JOML's sine
// and cosine, retaining the multiply/add order of its affine ZYX path.
public final class LimbRotation {
    private LimbRotation() {}

    public static boolean apply(Matrix4f pose, Matrix3f normal, float x) {
        int flags = pose.properties();
        if ((flags & Matrix4f.PROPERTY_AFFINE) == 0 || !Float.isFinite(x)
                || pose.getClass() != Matrix4f.class || normal.getClass() != Matrix3f.class)
            return false;

        float s = org.joml.Math.sin(x), c = org.joml.Math.cosFromSin(s, x);
        float a = pose.m10(), b = pose.m11(), d = pose.m12();
        float e = pose.m20(), f = pose.m21(), g = pose.m22();
        pose.m10(a*c + e*s).m11(b*c + f*s).m12(d*c + g*s);
        pose.m20(a*(-s) + e*c).m21(b*(-s) + f*c).m22(d*(-s) + g*c);
        // Component setters drop orthonormality even for a pure rotation.
        pose.assume(flags & ~(Matrix4f.PROPERTY_IDENTITY | Matrix4f.PROPERTY_TRANSLATION
                            | Matrix4f.PROPERTY_PERSPECTIVE));

        a = normal.m10; b = normal.m11; d = normal.m12;
        e = normal.m20; f = normal.m21; g = normal.m22;
        normal.m10 = a*c + e*s; normal.m11 = b*c + f*s; normal.m12 = d*c + g*s;
        normal.m20 = a*(-s) + e*c; normal.m21 = b*(-s) + f*c; normal.m22 = d*(-s) + g*c;
        return true;
    }
}
