package com.nowcent.homelab.minecraftclient.performance;

import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.core.Direction;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

// All segments of a factory connection use the same three centered
// rotations. Capture their actual result, including JOML's property flags.
// Never combine them with a translation or camera-dependent pose.
public final class FactoryPathTransform {
    private final Matrix4f identity = new Matrix4f(), model = new Matrix4f();
    private final Matrix3f normalIdentity = new Matrix3f(), normal = new Matrix3f();
    private float yaw, pitch, turn;
    private boolean valid;
    private int hits;

    public int hits() { return hits; }

    public SuperByteBuffer apply(SuperByteBuffer buffer, float y, float x, float end) {
        var pose = buffer.getTransforms().last();
        boolean clean = pose.pose().properties() == identity.properties()
            && pose.pose().equals(identity) && pose.normal().equals(normalIdentity);
        if (clean && valid && y == yaw && x == pitch && end == turn) {
            pose.pose().set(model);
            pose.normal().set(normal);
            hits++;
            return buffer;
        }
        buffer.rotateCentered(y, Direction.UP).rotateCentered(x, Direction.EAST)
              .rotateCentered(end, Direction.UP);
        if (clean) {
            model.set(pose.pose());
            normal.set(pose.normal());
            yaw = y;
            pitch = x;
            turn = end;
            valid = true;
        }
        return buffer;
    }
}
