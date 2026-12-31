package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BiomeManager.class, remap = false)
abstract class BiomeMixin implements com.nowcent.homelab.minecraftclient.performance.BiomeVolume.Source {
    @Override
    public boolean homelab$usesLevel(net.minecraft.client.multiplayer.ClientLevel level) {
        return noiseBiomeSource == level;
    }

    @Shadow @Final private long biomeZoomSeed;
    @Shadow @Final private BiomeManager.NoiseBiomeSource noiseBiomeSource;
    @Unique private static final MethodHandle homelab$nearest = homelab$lookup();

    @Unique
    private static MethodHandle homelab$lookup() {
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("BiomeCorner");
            return MethodHandles.publicLookup().findStatic(bridge, "nearest",
                MethodType.methodType(int.class, long.class, int.class, int.class, int.class));
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    // Only the eight-corner arithmetic is native. The world still resolves
    // the biome through its current source, including after a chunk update.
    @Inject(method = "getBiome", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$resolve(BlockPos pos, CallbackInfoReturnable<Holder<Biome>> result) throws Throwable {
        if (homelab$nearest == null) return;
        int x = pos.getX() - 2;
        int y = pos.getY() - 2;
        int z = pos.getZ() - 2;
        int corner = (int)homelab$nearest.invokeExact(biomeZoomSeed, x, y, z);
        result.setReturnValue(noiseBiomeSource.getNoiseBiome(
            (x >> 2) + (corner >> 2), (y >> 2) + ((corner >> 1) & 1), (z >> 2) + (corner & 1)));
    }
}
