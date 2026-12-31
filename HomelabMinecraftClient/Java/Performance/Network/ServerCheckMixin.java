package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ServerChecks;
import net.minecraft.client.multiplayer.resolver.AddressCheck;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ServerNameResolver.class, remap = false)
abstract class ServerCheckMixin {
    @Redirect(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/resolver/AddressCheck;createFromService()Lnet/minecraft/client/multiplayer/resolver/AddressCheck;"),
        require = 1)
    private static AddressCheck homelab$deferChecks() {
        return ServerChecks.INSTANCE;
    }
}
