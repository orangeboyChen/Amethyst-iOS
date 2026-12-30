package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MeshData.class, remap = false)
public interface QuadSortAccess {
    @Accessor("indexBuffer") void homelab$indices(ByteBufferBuilder.Result indices);
}
