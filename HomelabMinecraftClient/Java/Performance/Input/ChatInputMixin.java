package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ScreenInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChatScreen.class, remap = false)
abstract class ChatInputMixin {
    @Shadow protected EditBox input;
    @Shadow public abstract void handleChatInput(String text, boolean history);

    @Inject(method = "init", at = @At("RETURN"))
    private void homelab$chat(CallbackInfo ci) {
        ScreenInput.show(input, false, text -> {
            if (!text.isBlank()) handleChatInput(text, true);
            Minecraft.getInstance().setScreen(null);
        });
    }
}
