package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.MetalOutput;
import net.caffeinemc.mods.sodium.client.gl.arena.GlBufferArena;
import net.caffeinemc.mods.sodium.client.gl.buffer.GlBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GlBufferArena.class, remap = false)
abstract class TerrainBufferMixin {
    @Shadow public abstract GlBuffer getBufferObject();

    @Inject(method = "upload", at = @At("RETURN"), require = 1)
    private void homelab$invalidate(CallbackInfoReturnable<Boolean> ci) {
        if (MetalOutput.TERRAIN) MetalOutput.terrain(-1, getBufferObject().handle());
    }

    @Inject(method = "delete", at = @At("HEAD"), require = 1)
    private void homelab$release(CallbackInfo ci) {
        if (MetalOutput.TERRAIN) MetalOutput.terrain(-1, getBufferObject().handle());
    }
}
