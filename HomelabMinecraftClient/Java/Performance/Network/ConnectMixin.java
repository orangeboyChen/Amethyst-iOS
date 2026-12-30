package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ServerRetry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ConnectScreen.class, remap = false)
abstract class ConnectMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"))
    private static void homelab$connecting(Screen parent, Minecraft mc, ServerAddress address, ServerData data,
                                         boolean quickPlay, TransferState transfer, CallbackInfo ci) {
        ServerRetry.remember(data, transfer != null);
        System.err.println("[HOMELAB] interactive");
    }
}
