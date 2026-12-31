package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelChunk.class, remap = false)
abstract class EntityFastChunkHeightMixin {
    @Unique private boolean homelab$fixedHeight;
    @Unique private int homelab$firstSection;

    // The section array and its origin are fixed together for a client's
    // chunk lifetime. Modded chunk/level subclasses retain dynamic dispatch.
    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void homelab$initSectionOrigin(CallbackInfo ci) {
        LevelChunk chunk = (LevelChunk)(Object)this;
        if (chunk.getClass() == LevelChunk.class && chunk.getLevel() != null
                && chunk.getLevel().getClass() == ClientLevel.class && HudBatch.enabled) {
            homelab$firstSection = chunk.getMinSection();
            homelab$fixedHeight = true;
        }
    }

    @Redirect(method = {"getBlockState", "getFluidState(III)Lnet/minecraft/world/level/material/FluidState;"},
        require = 2, allow = 2, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/chunk/LevelChunk;getSectionIndex(I)I"))
    private int homelab$sectionIndex(LevelChunk chunk, int y) {
        return homelab$fixedHeight ? (y >> 4) - homelab$firstSection : chunk.getSectionIndex(y);
    }
}
