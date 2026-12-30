package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.EntityFastSlots;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage", remap = false)
abstract class EntityFastChunkSlotsMixin {
    @Shadow @Final private AtomicReferenceArray<?> chunks;
    @Unique private EntityFastSlots homelab$slots;

    // View radius changes allocate a fresh Storage and fill it via replace.
    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void homelab$initSlots(CallbackInfo ci) {
        if (HudBatch.enabled) homelab$slots = new EntityFastSlots(chunks.length());
    }

    @Redirect(method = "getChunk", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Ljava/util/concurrent/atomic/AtomicReferenceArray;get(I)Ljava/lang/Object;"))
    private Object homelab$read(AtomicReferenceArray<Object> slots, int index) {
        return homelab$slots == null ? slots.get(index) : homelab$slots.read(slots, index);
    }

    // Update the local slot before vanilla calls level.unload, which can reenter queries.
    @Redirect(method = "replace(ILnet/minecraft/world/level/chunk/LevelChunk;)V", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Ljava/util/concurrent/atomic/AtomicReferenceArray;getAndSet(ILjava/lang/Object;)Ljava/lang/Object;"))
    private Object homelab$replace(AtomicReferenceArray<Object> slots, int index, Object value) {
        return homelab$slots == null ? slots.getAndSet(index, value) : homelab$slots.replace(slots, index, value);
    }

    @Redirect(method = "replace(ILnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/chunk/LevelChunk;)Lnet/minecraft/world/level/chunk/LevelChunk;", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Ljava/util/concurrent/atomic/AtomicReferenceArray;compareAndSet(ILjava/lang/Object;Ljava/lang/Object;)Z"))
    private boolean homelab$compare(AtomicReferenceArray<Object> slots, int index, Object old, Object value) {
        return homelab$slots == null ? slots.compareAndSet(index, old, value)
            : homelab$slots.compare(slots, index, old, value);
    }
}
