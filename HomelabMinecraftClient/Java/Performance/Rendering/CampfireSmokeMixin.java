package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.SmokeBudget;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = CampfireBlockEntity.class, remap = false)
abstract class CampfireSmokeMixin {
    @Unique private static final boolean homelab$budget =
        System.getProperty("java.vm.name", "").contains("Zero")
            && !Boolean.getBoolean("homelab.fullDistantTicks");

    // Scope the budget to this cosmetic emission only. Let makeParticles
    // consume its normal world RNG before deciding whether to queue smoke.
    @Redirect(method = "particleTick", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/CampfireBlock;makeParticles(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;ZZ)V"))
    private static void homelab$smoke(Level level, BlockPos pos, boolean signal, boolean cooking) {
        if (!homelab$budget || signal || cooking) {
            CampfireBlock.makeParticles(level, pos, signal, cooking);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        boolean distant = level == mc.level && mc.isSameThread() && camera.isInitialized()
            && mc.options.particles().get() == ParticleStatus.MINIMAL
            && pos.distToCenterSqr(camera.getPosition()) > 64;
        Object previous = SmokeBudget.SOURCE.get();
        SmokeBudget.SOURCE.set(distant ? level : null);
        try {
            CampfireBlock.makeParticles(level, pos, signal, cooking);
        } finally {
            SmokeBudget.SOURCE.set(previous);
        }
    }
}
