package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.MachineLoad;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity", remap = false)
abstract class MachineTickMixin {
    @Shadow @Final private BlockEntity blockEntity;
    @Shadow @Final private BlockEntityTicker<?> ticker;
    @Unique private boolean homelab$eligible;
    @Unique private int homelab$lastFrame;
    @Unique private int homelab$skipped;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void homelab$classify(CallbackInfo ci) {
        homelab$eligible = ticker.getClass().getName().equals("com.simibubi.create.foundation.blockEntity.SmartBlockEntityTicker")
            && MachineLoad.supported(blockEntity.getClass().getName());
        homelab$lastFrame = MachineLoad.frameId()-1;
    }

    // The outer Level loop still handles removals, onLoad and pending tickers.
    // A rebound ticker gets its own first update even midway through a frame.
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$catchUp(CallbackInfo ci) {
        if (!homelab$eligible || !MachineLoad.inPass()) return;
        int current = MachineLoad.frameId();
        if (homelab$lastFrame == current && homelab$skipped < 3 && MachineLoad.distant(blockEntity)) {
            homelab$skipped++;
            ci.cancel();
            return;
        }
        homelab$lastFrame = current;
        homelab$skipped = 0;
    }
}
