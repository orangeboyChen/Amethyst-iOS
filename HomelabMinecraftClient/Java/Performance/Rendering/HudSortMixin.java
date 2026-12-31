package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.nowcent.homelab.minecraftclient.performance.QuadSortBatch;
import java.util.SequencedMap;
import net.caffeinemc.mods.sodium.client.util.sorting.VertexSorters;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MultiBufferSource.BufferSource.class, remap = false)
abstract class HudSortMixin {
    @Shadow @Final protected ByteBufferBuilder sharedBuffer;
    @Shadow @Final protected SequencedMap<RenderType, ByteBufferBuilder> fixedBuffers;
    @Unique private static boolean homelab$reported;

    // BufferSource discards SortState. Only handle Sodium's orthographic Z
    // comparator. Preserve custom sorters and perspective closest-point mode.
    @ModifyExpressionValue(method = "endBatch(Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/BufferBuilder;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;sortOnUpload()Z"),
        require = 1, allow = 1)
    private boolean homelab$sorted(boolean requested, @Local(argsOnly = true) RenderType layer,
                                    @Local MeshData mesh) {
        if (!requested || !RenderSystem.isOnRenderThread()) return requested;
        var sorting = RenderSystem.getVertexSorting();
        if (sorting != VertexSorters.orthographicZ() ||
                !QuadSortBatch.write(mesh, fixedBuffers.getOrDefault(layer, sharedBuffer), sorting)) return true;
        if (!homelab$reported) {
            homelab$reported = true;
            if ("1".equals(System.getenv("HOMELAB_PROFILE"))) System.err.println("[HudSort] native Z order active");
        }
        return false;
    }
}
