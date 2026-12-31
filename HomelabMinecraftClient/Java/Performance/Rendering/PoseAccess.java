package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = PoseStack.Pose.class, remap = false)
public interface PoseAccess {
    @Accessor("trustedNormals") boolean homelab$trustedNormals();
}
