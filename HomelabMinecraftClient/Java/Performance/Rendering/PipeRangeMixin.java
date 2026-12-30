package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.PipeRange;
import com.nowcent.homelab.minecraftclient.performance.MachineDispatch;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Shadow;
import com.simibubi.create.content.fluids.PipeConnection;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.PipeConnection", remap = false)
abstract class PipeRangeMixin {
    @Shadow private void spawnParticlesInner(Level level, BlockPos pos, FluidStack stack) { throw new AssertionError(); }
    @Shadow private void spawnSplashOnRimInner(Level level, BlockPos pos, FluidStack stack) { throw new AssertionError(); }

    // Dispatch the original particle implementation without creating the
    // Supplier and Runnable. Preserve overrides on nonstandard connections.
    @Redirect(method = "tickFlowProgress", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/fluids/PipeConnection;spawnParticles(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/neoforged/neoforge/fluids/FluidStack;)V"))
    private void homelab$particles(PipeConnection pipe, Level level, BlockPos pos, FluidStack stack) {
        if (pipe == (Object)this && pipe.getClass() == PipeConnection.class && MachineDispatch.direct(false))
            spawnParticlesInner(level, pos, stack);
        else pipe.spawnParticles(level, pos, stack);
    }

    @Redirect(method = "tickFlowProgress", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/fluids/PipeConnection;spawnSplashOnRim(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/neoforged/neoforge/fluids/FluidStack;)V"))
    private void homelab$splash(PipeConnection pipe, Level level, BlockPos pos, FluidStack stack) {
        if (pipe == (Object)this && pipe.getClass() == PipeConnection.class && MachineDispatch.direct(false))
            spawnSplashOnRimInner(level, pos, stack);
        else pipe.spawnSplashOnRim(level, pos, stack);
    }

    // Keep the actual distance function, including sublevel transforms.
    // Only particle emission uses this shortcut. Flow, pressure and splash
    // events still run for every connection in their original order.
    @Redirect(method = {"spawnParticlesInner", "spawnSplashOnRimInner"}, require = 2, allow = 2,
        at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/fluids/PipeConnection;isRenderEntityWithinDistance(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean homelab$pipeRange(BlockPos pos) {
        PipeRange cache = PipeRange.CLIENT;
        if (!cache.active() || pos.getClass() != BlockPos.class)
            return PipeConnection.isRenderEntityWithinDistance(pos);
        var camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null) return PipeConnection.isRenderEntityWithinDistance(pos);
        var eye = camera.position();
        int id = camera.getId();
        if (cache.matches(pos, eye, id)) return cache.value();
        return cache.remember(pos, eye, id, PipeConnection.isRenderEntityWithinDistance(pos));
    }
}
