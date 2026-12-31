package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.QuadCache;

import com.nowcent.homelab.minecraftclient.performance.ServerChecks;
import com.nowcent.homelab.minecraftclient.performance.LeafCache;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.concurrent.locks.LockSupport;
import org.spongepowered.asm.mixin.Unique;
import com.nowcent.homelab.minecraftclient.performance.ClientCatchUp;
import com.nowcent.homelab.minecraftclient.performance.FrameTrace;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, remap = false)
abstract class BootstrapMixin {
    @Inject(method = "runTick(Z)V", at = @At("RETURN"), require = 1)
    private void homelab$sampleFrame(CallbackInfo ci) {
        FrameTrace.frame((Minecraft)(Object)this);
    }

    @Inject(method = "runTick(Z)V", at = @At("HEAD"), require = 1)
    private void homelab$beginFrame(CallbackInfo ci) {
        ClientCatchUp.beginFrame();
        if (com.nowcent.homelab.minecraftclient.performance.MetalOutput.TERRAIN)
            com.nowcent.homelab.minecraftclient.performance.MetalOutput.terrain(-5, 0);
    }

    @Inject(method = "runTick(Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;tick()V"), require = 1)
    private void homelab$beforeTick(CallbackInfo ci) {
        ClientCatchUp.beforeTick();
        FrameTrace.beforeTick();
    }

    @Inject(method = "runTick(Z)V", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/Minecraft;tick()V"), require = 1)
    private void homelab$afterTick(CallbackInfo ci) {
        FrameTrace.afterTick();
    }

    @Unique private long homelab$lastLoadFrame;

    // The bundled GLFW implements glfwWaitEventsTimeout as an empty method.
    // Vanilla spins on the render thread at 60 FPS even though UIKit covers
    // the loading overlay. Give model workers CPU time without blocking input
    // in playable screens or delaying in-world ticks.
    @Redirect(method = "runTick(Z)V", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V"), require = 1)
    private void homelab$loadFrame(int limit) {
        Minecraft client = (Minecraft)(Object)this;
        if (client.isGameLoadFinished() || client.level != null || client.getOverlay() == null) {
            homelab$lastLoadFrame = 0;
            RenderSystem.limitDisplayFPS(limit);
            return;
        }

        long interval = 1_000_000_000L / Math.max(1, Math.min(5, limit));
        long left = interval - (System.nanoTime() - homelab$lastLoadFrame);
        if (homelab$lastLoadFrame != 0 && left > 0) LockSupport.parkNanos(left);
        homelab$lastLoadFrame = System.nanoTime();
    }

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void homelab$preloadGeometry(CallbackInfo ci) {
        LeafCache.start();
        QuadCache.start();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void homelab$prepareNetwork(CallbackInfo ci) {
        LeafCache.saveAsync();
        ServerChecks.INSTANCE.warmUp();
    }
}
