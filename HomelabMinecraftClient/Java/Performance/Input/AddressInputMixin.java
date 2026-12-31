package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ScreenInput;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DirectJoinServerScreen.class, remap = false)
abstract class AddressInputMixin {
    @Shadow private EditBox ipEdit;
    @Shadow private Button selectButton;

    @Inject(method = "init", at = @At("RETURN"))
    private void homelab$keyboard(CallbackInfo ci) {
        ScreenInput.show(ipEdit, true, address -> {
            if (selectButton.active) selectButton.onPress();
        });
    }
}
