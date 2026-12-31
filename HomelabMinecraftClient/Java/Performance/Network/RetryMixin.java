package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ServerRetry;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DisconnectedScreen.class, remap = false)
abstract class RetryMixin {
    @Shadow @Final private LinearLayout layout;
    @Shadow @Final private Screen parent;

    @Inject(method = "init", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V"), require = 1)
    private void homelab$retry(CallbackInfo ci) {
        System.err.println("[HOMELAB] disconnected");
        String ip = ServerRetry.address();
        if (ip == null || ip.isBlank()) return;
        LinearLayout actions = LinearLayout.horizontal().spacing(4);
        actions.addChild(Button.builder(Component.literal("重新连接"),
            button -> ServerRetry.open(parent, ip, false)).width(98).build());
        actions.addChild(Button.builder(Component.literal("修改地址"),
            button -> ServerRetry.open(parent, ip, true)).width(98).build());
        layout.addChild(actions);
    }
}
