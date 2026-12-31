package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.EntityFastChunkWindow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Level.class, remap = false)
abstract class EntityFastLevelChunksMixin {
    @Redirect(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
        require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/chunk/ChunkSource;getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess homelab$liveChunk(ChunkSource source, int x, int z, ChunkStatus status, boolean load) {
        return source instanceof EntityFastChunkWindow.Owner window
            ? window.homelab$lookupChunk(x,z,status,load) : source.getChunk(x,z,status,load);
    }
}
