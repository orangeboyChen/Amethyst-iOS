package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.nowcent.homelab.minecraftclient.performance.MetalGeometry;
import com.nowcent.homelab.minecraftclient.performance.SharedGeometryStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BufferBuilder.class, remap = false)
abstract class GeometryBufferMixin implements MetalGeometry.Sink {
    @Shadow @Final private ByteBufferBuilder buffer;
    @Shadow @Final private VertexFormat format;
    @Shadow @Final private VertexFormat.Mode mode;
    @Shadow @Final private int vertexSize;
    @Shadow private int vertices, elementsToFill;
    @Shadow private boolean building;
    @Shadow private long vertexPointer;
    @Unique private MetalGeometry homelab$batch;

    @Override
    public MetalGeometry homelab$batch(VertexFormat expected) {
        if (!building || format != expected || mode != VertexFormat.Mode.QUADS || (vertices & 3) != 0
                || (vertices != 0 && elementsToFill != 0)) return null;
        if (homelab$batch == null) homelab$batch = MetalGeometry.acquire();
        return homelab$batch;
    }

    // Reserve in submission order. Store only relative offsets because
    // ByteBufferBuilder can relocate the backing storage on the next draw.
    @Override
    public int homelab$reserve(int count, boolean promote) {
        int bytes = count * vertexSize;
        int offset = vertices * vertexSize;
        vertexPointer = buffer.reserve(bytes) + bytes - vertexSize;
        if (promote)
            vertexPointer = ((SharedGeometryStorage.Owner)buffer).homelab$promote(vertexPointer);
        elementsToFill = 0;
        vertices += count;
        return offset;
    }

    @Inject(method = "storeMesh", at = @At("RETURN"), require = 1)
    private void homelab$flush(CallbackInfoReturnable<MeshData> result) {
        if (homelab$batch != null) {
            homelab$batch.finish(result.getReturnValue());
            homelab$batch = null;
        }
    }
}
