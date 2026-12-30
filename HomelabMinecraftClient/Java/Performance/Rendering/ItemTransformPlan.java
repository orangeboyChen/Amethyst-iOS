package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.neoforged.neoforge.common.util.TransformationHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Each model owns a plan per hand. Only the angle conversion is reusable.
// Retain both original PoseStack operations and their exact order, including
// the normal matrix updates for mirrored and non-uniform scale.
public final class ItemTransformPlan {
    private static final float RAD = 0.017453292F;
    private final boolean mirrored;
    private final float sign;
    private final Vector3f before, after;
    private final Quaternionf first, second;

    public ItemTransformPlan(ItemTransform transform, boolean left) {
        mirrored = left;
        sign = left ? -1F : 1F;
        before = new Vector3f(transform.rotation);
        after = new Vector3f(transform.rightRotation);
        first = new Quaternionf().rotationXYZ(before.x * RAD, (left ? -before.y : before.y) * RAD,
            (left ? -before.z : before.z) * RAD);
        second = TransformationHelper.quatFromXYZ(after.x, after.y * sign, after.z * sign, true);
    }

    // Compare the live public vectors without twelve floatToIntBits calls
    // in the interpreter. Reciprocals distinguish +0 from -0. NaNs miss.
    private static boolean same(Vector3f a, Vector3f b) {
        return a.x == b.x && a.y == b.y && a.z == b.z
            && (a.x != 0 || 1F / a.x == 1F / b.x)
            && (a.y != 0 || 1F / a.y == 1F / b.y)
            && (a.z != 0 || 1F / a.z == 1F / b.z);
    }

    public boolean matches(ItemTransform transform, boolean left) {
        return left == mirrored && same(before,transform.rotation) && same(after,transform.rightRotation);
    }

    public void apply(ItemTransform transform, PoseStack stack) {
        Vector3f offset = transform.translation;
        stack.translate(sign * offset.x, offset.y, offset.z);
        stack.mulPose(first);
        Vector3f scale = transform.scale;
        stack.scale(scale.x, scale.y, scale.z);
        stack.mulPose(second);
    }
}
