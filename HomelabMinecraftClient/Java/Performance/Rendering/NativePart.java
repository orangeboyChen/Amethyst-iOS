package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

public interface NativePart {
    int[] homelab$partVertices();

    interface Leaf {
        int[] homelab$bodyCube();
        int[] homelab$boneMesh();
    }

    interface Machine {
        boolean homelab$drawMachine(net.minecraft.world.level.block.entity.BlockEntity entity,
                                    PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers);
    }

    interface Spindle {
        boolean homelab$instance(PoseStack pose, VertexConsumer consumer, int light, int axis,
                                 float time, float speed, float offset);
        boolean homelab$submit(PoseStack pose, VertexConsumer consumer, int axis, float angle);
    }
}
