package com.nowcent.homelab.minecraftclient.performance;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// The three suspension rays often cross the same canonical full block
// shape. Share only its local geometry. Never cache world positions, hits,
// moving structures, interaction overrides or custom shape decompositions.
public final class WheelMountBoxes {
    private WheelMountBoxes() {}

    private static final class Full {
        static final List<AABB> boxes = List.copyOf(Shapes.block().toAabbs());
        static {
            if ("1".equals(System.getenv("HOMELAB_PROFILE")))
                System.err.println("[WheelMount] shared full-block clip geometry active");
        }
    }

    public static List<AABB> boxes(VoxelShape shape) {
        return shape == Shapes.block() ? Full.boxes : shape.toAabbs();
    }
}
