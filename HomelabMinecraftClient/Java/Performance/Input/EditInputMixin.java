package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ScreenInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EditBox.class, remap = false)
abstract class EditInputMixin {
    @Shadow private boolean isEditable;

    @Inject(method = "onClick", at = @At("RETURN"))
    private void homelab$edit(double x, double y, CallbackInfo ci) {
        EditBox box = (EditBox)(Object)this;
        if (isEditable && box.isActive() && box.isVisible()) {
            ScreenInput.show(box, Minecraft.getInstance().screen instanceof DirectJoinServerScreen, ignored -> {});
        }
    }
}
