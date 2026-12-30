package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.nowcent.homelab.minecraftclient.performance.HudBarState;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import java.util.Collections;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = MultiBufferSource.BufferSource.class, remap = false)
abstract class HudBarBufferMixin implements HudBarState {
    @Shadow @Final protected Map<RenderType, BufferBuilder> startedBuilders;

    @Override public boolean homelab$emptyBuffers() {
        return getClass() == (Class<?>)MultiBufferSource.BufferSource.class && startedBuilders.isEmpty();
    }

    // After endLastBatch, vanilla still traverses every fixed layer even if
    // there are no builders left. Preserve real flushes and subclass hooks.
    @Redirect(method = "endBatch()V", require = 1, allow = 1,
        at = @At(value = "INVOKE", target = "Ljava/util/SequencedMap;keySet()Ljava/util/Set;"))
    private Set<RenderType> homelab$pendingLayers(SequencedMap<RenderType, ByteBufferBuilder> fixed) {
        return HudBatch.enabled && homelab$emptyBuffers() ? Collections.emptySet() : fixed.keySet();
    }
}
