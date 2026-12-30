package com.nowcent.homelab.minecraftclient.performance;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class TrackVisibility {
    private TrackVisibility() {}

    public static boolean cameraTranslation(Matrix4f model, double x, double y, double z) {
        return (model.properties() & Matrix4fc.PROPERTY_TRANSLATION) != 0
            && model.m30() == (float)x && model.m31() == (float)y && model.m32() == (float)z;
    }

    // A frozen debug frustum or a second camera may differ from the live
    // projection. Reject a curve only when both tests place it offscreen.
    public static boolean outside(Matrix4f projection, Matrix4f view,
                                  double x, double y, double z, double u, double v, double w) {
        Matrix4f clip = new Matrix4f(projection).mul(view);
        return clip.isFinite() && !clip.testAab((float)x, (float)y, (float)z, (float)u, (float)v, (float)w);
    }
}
