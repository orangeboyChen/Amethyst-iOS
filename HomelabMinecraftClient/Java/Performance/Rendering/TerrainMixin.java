package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DefaultChunkRenderer.class, remap = false)
abstract class TerrainMixin {
    @Inject(method = "render", at = @At("HEAD"), require = 1)
    private void homelab$terrain(ChunkRenderMatrices matrices, CommandList commands, ChunkRenderListIterable regions,
            TerrainRenderPass pass, CameraTransform camera, boolean indexed, CallbackInfo ci) {
        if (!pass.isTranslucent()) MetalOutput.terrain(pass.supportsFragmentDiscard() ? 2 : 1, 0);
    }

    @Inject(method = "render", at = @At("RETURN"), require = 1)
    private void homelab$endTerrain(CallbackInfo ci) {
        MetalOutput.terrain(0, 0);
    }
}
