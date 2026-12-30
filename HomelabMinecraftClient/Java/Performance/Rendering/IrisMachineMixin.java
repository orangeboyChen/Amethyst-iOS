package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.NativePart;
import java.util.LinkedHashMap;
import java.util.function.Function;
import net.irisshaders.batchedentityrendering.impl.FullyBufferedMultiBufferSource;
import net.irisshaders.batchedentityrendering.impl.SegmentedBufferBuilder;
import net.irisshaders.batchedentityrendering.impl.ordering.GraphTranslucencyRenderOrderManager;
import net.irisshaders.batchedentityrendering.impl.ordering.RenderOrderManager;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.*;

@Pseudo
@Mixin(targets = "net.irisshaders.batchedentityrendering.impl.FullyBufferedMultiBufferSource", remap = false)
abstract class IrisMachineMixin implements NativePart.MachineBuffers {
    @Shadow @Final private RenderOrderManager renderOrderManager;
    @Shadow @Final private SegmentedBufferBuilder[] builders;
    @Shadow @Final private LinkedHashMap<RenderType, Integer> affinities;
    @Shadow private Function<RenderType, RenderType> wrappingFunction;
    @Shadow private boolean isReady;
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private int homelab$reused, homelab$checked;

    // Outside a group, begin() only inserts this type in the graph.
    // A live affinity proves the insertion already ran. readyUp resets
    // the graph and the affinity map together. Never retain a builder.
    @Override
    public VertexConsumer homelab$openLayer(RenderType layer) {
        if (isReady || wrappingFunction != null || getClass() != (Class<?>)FullyBufferedMultiBufferSource.class
                || renderOrderManager.getClass() != GraphTranslucencyRenderOrderManager.class
                || ((IrisGroupAccess)renderOrderManager).homelab$inGroup()
                || (layer != RenderType.solid() && layer != RenderType.cutout() && layer != RenderType.cutoutMipped()))
            return null;
        Integer slot = affinities.get(layer);
        if (slot == null) return null;
        VertexConsumer current = builders[slot].getBuffer(layer);
        if (homelab$trace) {
            if ((homelab$reused & 127) == 0) {
                if (((FullyBufferedMultiBufferSource)(Object)this).getBuffer(layer) != current)
                    throw new AssertionError("Iris layer changed");
                homelab$checked++;
            }
            if (++homelab$reused % 10000 == 0)
                System.err.println("[GeoTrace] Iris layers=" + homelab$reused + " checked=" + homelab$checked);
        }
        return current;
    }
}
