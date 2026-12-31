package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.SignLayout;
import net.minecraft.client.gui.font.FontSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FontSet.class, remap = false)
abstract class SignFontMixin {
    // Both resource pack changes and font option changes can alter advances.
    @Inject(method = {"reload(Ljava/util/List;Ljava/util/Set;)V", "reload(Ljava/util/Set;)V", "close()V"},
            at = @At("HEAD"), require = 3)
    private void homelab$invalidateSignWidths(CallbackInfo ci) {
        SignLayout.invalidate();
    }
}
