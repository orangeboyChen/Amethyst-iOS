package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.WheelMountBoxes;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = VoxelShape.class, remap = false)
abstract class WheelMountClipMixin {
    @Unique private static final boolean homelab$reuseClipBoxes =
        System.getProperty("java.vm.name", "").contains("Zero") && !Boolean.getBoolean("homelab.disableClipBoxes");

    // Only the read-only input to AABB.clip. Keep the normal empty, short
    // ray and inside-shape paths and fresh lists for public toAabbs callers.
    @Redirect(method = "clip", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/phys/shapes/VoxelShape;toAabbs()Ljava/util/List;"))
    private List<AABB> homelab$clipBoxes(VoxelShape shape) {
        return homelab$reuseClipBoxes ? WheelMountBoxes.boxes(shape) : shape.toAabbs();
    }
}
