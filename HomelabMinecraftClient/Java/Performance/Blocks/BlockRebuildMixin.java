package com.nowcent.homelab.minecraftclient.performance.mixin;

import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Blocks.class, remap = false)
abstract class BlockRebuildMixin {
    @Unique private static long homelab$start;

    @Inject(method = "rebuildCache", at = @At("HEAD"), require = 1)
    private static void homelab$startRebuild(CallbackInfo ci) {
        homelab$start = System.nanoTime();
    }

    @Inject(method = "rebuildCache", at = @At("RETURN"), require = 1)
    private static void homelab$endRebuild(CallbackInfo ci) {
        System.err.println("[HOMELAB] block rebuildMs=" + (System.nanoTime() - homelab$start) / 1_000_000);
    }
}
