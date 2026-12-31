package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.EntityFastChunkWindow;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage", remap = false)
abstract class EntityFastChunkInvalidationMixin {
    @Shadow @Final ClientChunkCache this$0;

    // Both array mutations precede level.unload, which may reenter getChunk.
    @Inject(method = "replace(ILnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("HEAD"), require = 1)
    private void homelab$replaceChunk(CallbackInfo ci) {
        ((EntityFastChunkWindow.Owner)this$0).homelab$forgetChunks();
    }

    @Inject(method = "replace(ILnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/chunk/LevelChunk;)Lnet/minecraft/world/level/chunk/LevelChunk;",
        at = @At("HEAD"), require = 1)
    private void homelab$compareChunk(CallbackInfoReturnable<LevelChunk> ci) {
        ((EntityFastChunkWindow.Owner)this$0).homelab$forgetChunks();
    }
}
