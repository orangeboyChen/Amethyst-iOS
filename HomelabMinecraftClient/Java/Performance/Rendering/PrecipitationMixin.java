package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.WeatherNoise;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = LevelRenderer.class, remap = false)
abstract class PrecipitationMixin {
    @Unique private static final boolean homelab$compactWeather =
        System.getProperty("java.vm.name", "").contains("Zero")
        && !Boolean.getBoolean("homelab.fullWeather");

    @Unique private final WeatherNoise homelab$noise = new WeatherNoise();

    @Redirect(method = "renderSnowAndRain", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/util/RandomSource;create(J)Lnet/minecraft/util/RandomSource;"),
        require = 1, allow = 1)
    private RandomSource homelab$column(long seed) {
        return homelab$compactWeather ? homelab$noise.forSeed(seed) : RandomSource.create(seed);
    }

    // Fast graphics builds a square of precipitation columns every frame.
    // Preserve the regular fancy override and the game's weather simulation.
    @ModifyConstant(method = "renderSnowAndRain", constant = @Constant(intValue = 5),
                    require = 1, allow = 1)
    private int homelab$weatherRadius(int radius) {
        return homelab$compactWeather ? 3 : radius;
    }
}
