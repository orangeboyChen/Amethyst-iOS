package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Level.class, remap = false)
abstract class EntityFastLevelHeightMixin {
    @Unique private int homelab$bottom;
    @Unique private int homelab$top;

    // A new dimension gets a new ClientLevel. Only cache the fixed build
    // bounds, never the block or fluid returned at the requested position.
    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void homelab$initHeight(CallbackInfo ci) {
        Level level = (Level)(Object)this;
        if (level.getClass() == ClientLevel.class && HudBatch.enabled) {
            homelab$bottom = level.getMinBuildHeight();
            homelab$top = level.getMaxBuildHeight();
        }
    }

    @Redirect(method = {"getBlockState", "getFluidState"}, require = 2, allow = 2,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isOutsideBuildHeight(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean homelab$outsideLevel(Level level, BlockPos pos) {
        if (homelab$top <= homelab$bottom) return level.isOutsideBuildHeight(pos);
        int y = pos.getY();
        return y < homelab$bottom || y >= homelab$top;
    }
}
