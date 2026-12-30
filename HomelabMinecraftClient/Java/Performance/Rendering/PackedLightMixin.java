package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.SectionLights;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LevelRenderer.class, remap = false)
abstract class PackedLightMixin {
    // After emissiveRendering, before the paired sky/block reads. Preserve
    // dynamic block emission and the caller's sublevel light correction.
    @Inject(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
        at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/world/level/BlockAndTintGetter;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"),
        cancellable = true, require = 1, allow = 1)
    private static void homelab$light(BlockAndTintGetter getter, BlockState state, BlockPos pos,
                                      CallbackInfoReturnable<Integer> ci) {
        if (!SectionLights.enabled() || getter.getClass() != ClientLevel.class || !RenderSystem.isOnRenderThread()) return;
        LevelLightEngine engine = getter.getLightEngine();
        if (engine.getClass() != LevelLightEngine.class) return;
        int packed = ((SectionLights.Source)engine).homelab$sample(pos);
        if (packed < 0) return;
        int emission = state.getLightEmission(getter, pos);
        if (emission > ((packed >>> 4) & 15)) packed = (packed & 0xf00000) | (emission << 4);
        ci.setReturnValue(packed);
    }
}
