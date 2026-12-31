package com.nowcent.homelab.minecraftclient.performance.mixin;
import com.nowcent.homelab.minecraftclient.performance.ColorSample;

import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.renderer.FogRenderer", remap = false)
abstract class FogRendererMixin {
    @Unique private static final ColorSample homelab$colors = new ColorSample();

    @Redirect(method = "setupColor",
              at = @At(value = "INVOKE", target =
                  "Lnet/minecraft/util/CubicSampler;gaussianSampleVec3(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)Lnet/minecraft/world/phys/Vec3;"),
              require = 1)
    private static Vec3 homelab$sample(Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        return homelab$colors.sample(pos, fetcher);
    }
}
