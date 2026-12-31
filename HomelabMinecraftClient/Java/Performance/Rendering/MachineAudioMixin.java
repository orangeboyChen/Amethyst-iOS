package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.MachineDispatch;
import java.util.function.Supplier;
import net.createmod.catnip.platform.CatnipServices;
import net.createmod.catnip.platform.services.PlatformHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.base.KineticBlockEntity", remap = false)
abstract class MachineAudioMixin {
    @Shadow public abstract void tickAudio();

    // Redirect only the dispatch. The original Supplier remains available
    // for other executors, and other mods' tick return hooks still run.
    @Redirect(method = "tick", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/createmod/catnip/platform/services/PlatformHelper;executeOnClientOnly(Ljava/util/function/Supplier;)V"))
    private void homelab$audio(PlatformHelper executor, Supplier<Runnable> task) {
        if (executor == CatnipServices.PLATFORM && MachineDispatch.direct(true)) tickAudio();
        else executor.executeOnClientOnly(task);
    }
}
