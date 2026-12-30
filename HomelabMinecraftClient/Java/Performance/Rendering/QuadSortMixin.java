package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.nowcent.homelab.minecraftclient.performance.QuadSortBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.SegmentedBufferBuilder", remap = false)
abstract class QuadSortMixin {
    @Shadow @Final private Map<RenderType, Object> buffers;
    @Shadow @Final private Map<RenderType, BufferBuilder> builders;
    @Unique private static final boolean homelab$reuse = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableOpenSegments");
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$hits;

    // The outer source has already recorded ordering and selected this
    // segment. Read the live maps on every request so a flush, eviction or
    // layer wrap cannot return a stale builder. Keep Iris' timestamp update.
    @Inject(method = "getBuffer", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$open(RenderType layer, CallbackInfoReturnable<VertexConsumer> result) {
        if (!homelab$reuse || layer.mode() != VertexFormat.Mode.QUADS) return;
        BufferBuilder current = builders.get(layer);
        if (current == null || !(buffers.get(layer) instanceof SegmentUse owner)) return;
        owner.homelab$touch();
        if (homelab$trace && ++homelab$hits % 50000 == 0)
            System.err.println("[Geometry] open segments=" + homelab$hits);
        result.setReturnValue(current);
    }

    // Iris 1.8.14 discards the SortState at this one call site. Other callers
    // can retain it for camera changes, so leave MeshData.sortQuads intact.
    @Redirect(method = "lambda$getSegments$2", require = 0, at = @At(value = "INVOKE", target =
        "Lcom/mojang/blaze3d/vertex/MeshData;sortQuads(Lcom/mojang/blaze3d/vertex/ByteBufferBuilder;Lcom/mojang/blaze3d/vertex/VertexSorting;)Lcom/mojang/blaze3d/vertex/MeshData$SortState;"))
    private MeshData.SortState homelab$sort(MeshData mesh, ByteBufferBuilder buffer, VertexSorting sort) {
        return QuadSortBatch.write(mesh, buffer, sort) ? null : mesh.sortQuads(buffer, sort);
    }
}
