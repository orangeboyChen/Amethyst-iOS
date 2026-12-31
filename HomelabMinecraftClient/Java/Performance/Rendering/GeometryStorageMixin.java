package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.nowcent.homelab.minecraftclient.performance.SharedGeometryStorage;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Retain ByteBufferBuilder's normal Result generation, offsets and compaction.
// Change the owner only at the existing allocation/relocation boundaries.
@Mixin(value = ByteBufferBuilder.class, remap = false)
abstract class GeometryStorageMixin implements SharedGeometryStorage.Owner {
    @Shadow @Final private static MemoryUtil.MemoryAllocator ALLOCATOR;
    @Shadow private int capacity;
    @Shadow private int writeOffset;
    @Shadow private long pointer;
    @Unique private boolean homelab$shared;

    // Only promote builders actually preparing a Metal dispatch. Ordinary
    // chunk builders and small batches must never consume the shared pool.
    @Override
    public long homelab$promote(long last) {
        if (homelab$shared || pointer == 0) return last;
        long next = SharedGeometryStorage.acquire(capacity);
        if (next == 0) return last;
        long offset = last - pointer;
        MemoryUtil.memCopy(pointer, next, writeOffset);
        ALLOCATOR.free(pointer);
        pointer = next;
        homelab$shared = true;
        return next + offset;
    }

    @Redirect(method = "resize", require = 1, at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/system/MemoryUtil$MemoryAllocator;realloc(JJ)J"))
    private long homelab$grow(MemoryUtil.MemoryAllocator allocator, long old, long size) {
        if (!homelab$shared) return allocator.realloc(old, size);
        long next = SharedGeometryStorage.acquire(size);
        boolean shared = next != 0;
        if (!shared) next = allocator.malloc(size);
        if (next == 0) throw new OutOfMemoryError("Mesh allocation failed");
        MemoryUtil.memCopy(old, next, Math.min(capacity, size));
        homelab$free(allocator, old);
        homelab$shared = shared;
        return next;
    }

    @Redirect(method = "close", require = 1, at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/system/MemoryUtil$MemoryAllocator;free(J)V"))
    private void homelab$free(MemoryUtil.MemoryAllocator allocator, long ptr) {
        if (homelab$shared) SharedGeometryStorage.release(ptr);
        else allocator.free(ptr);
        homelab$shared = false;
    }
}
