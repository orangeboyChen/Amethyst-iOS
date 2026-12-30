package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.EntityFastChunkWindow;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientChunkCache.class, remap = false)
abstract class EntityFastChunkWindowMixin implements EntityFastChunkWindow.Owner {
    @Shadow @Final ClientLevel level;
    @Unique private EntityFastChunkWindow<LevelChunk> homelab$window;
    @Unique private static final boolean homelab$windowTrace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private int homelab$hits, homelab$checks;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void homelab$newWindow(CallbackInfo ci) {
        if (HudBatch.enabled && com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions.liveChunks
                && ((Object)this).getClass() == ClientChunkCache.class && level.getClass() == ClientLevel.class)
            homelab$window = new EntityFastChunkWindow<>();
    }

    @Inject(method = {"updateViewCenter","updateViewRadius"}, at = {@At("HEAD"),@At("RETURN")}, require = 4)
    private void homelab$viewMoved(CallbackInfo ci) {
        homelab$forgetChunks();
    }

    @Override public void homelab$forgetChunks() {
        if (homelab$window != null) homelab$window.invalidate();
    }

    @Override public ChunkAccess homelab$lookupChunk(int x, int z, ChunkStatus status, boolean load) {
        var cache = (ClientChunkCache)(Object)this;
        var window = homelab$window;
        if (window == null) return cache.getChunk(x,z,status,load);
        var container = SubLevelContainer.getContainer(level);
        int stamp = window.begin(container);
        if (stamp < 0) return cache.getChunk(x,z,status,load);
        LevelChunk chunk = window.find(x,z);
        if (chunk != null) {
            if (homelab$windowTrace) {
                if ((homelab$hits & 255) == 0) {
                    if (chunk != cache.getChunk(x,z,status,load)) throw new AssertionError("Stale client chunk");
                    homelab$checks++;
                }
                if (++homelab$hits % 50000 == 0)
                    System.err.println("[Collision] live chunks="+homelab$hits+" checked="+homelab$checks);
            }
            return chunk;
        }
        chunk = cache.getChunk(x,z,status,load);
        // The pinned client resolves every status to the same loaded chunk.
        // Plot bounds are final per container. Never retain a plot, empty
        // placeholder, missing chunk or custom chunk implementation.
        if (chunk != null && chunk.getClass() == LevelChunk.class && !container.inBounds(x,z))
            window.put(stamp,x,z,chunk);
        return chunk;
    }
}
