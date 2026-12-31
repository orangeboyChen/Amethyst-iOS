package com.nowcent.homelab.minecraftclient.performance.mixin;
import com.nowcent.homelab.minecraftclient.performance.ColorSample;

import com.nowcent.homelab.minecraftclient.performance.ClientCatchUp;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.PipeRange;
import com.nowcent.homelab.minecraftclient.performance.MachineLoad;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientLevel", remap = false)
abstract class ClientLevelMixin {
    @Unique private final ColorSample homelab$colors = new ColorSample();

    @Unique private static final boolean homelab$reuseRange = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disablePipeRange");

    @WrapOperation(method = "tickEntities", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientLevel;tickBlockEntities()V"))
    private void homelab$pipePass(ClientLevel level, Operation<Void> tick) {
        PipeRange range = PipeRange.CLIENT;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || !mc.isSameThread() || range.active() || MachineLoad.inPass()) {
            tick.call(level);
            return;
        }
        if (homelab$reuseRange) range.begin();
        MachineLoad.beginPass(level, mc);
        try { tick.call(level); }
        finally { MachineLoad.endPass(); if (homelab$reuseRange) range.end(); }
    }

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$remoteTick(Entity entity, CallbackInfo ci) {
        if (ClientCatchUp.coalesce(entity)) ci.cancel();
    }

    @Redirect(method = "getSkyColor",
              at = @At(value = "INVOKE", target =
                  "Lnet/minecraft/util/CubicSampler;gaussianSampleVec3(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)Lnet/minecraft/world/phys/Vec3;"),
              require = 1)
    private Vec3 homelab$sample(Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        return homelab$colors.sample(pos, fetcher);
    }
}
