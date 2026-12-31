package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBarState;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GuiGraphics.class, remap = false)
abstract class HudBarMixin {
    @Shadow private boolean managed;
    @Unique private static boolean homelab$reportedBar;

    // The first two fills are consecutive GUI_OVERLAY quads. Defer only
    // the background's flush. The foreground still flushes with vanilla
    // depth state before cooldown evaluation or any NeoForge decoration.
    @Redirect(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
        require = 1, allow = 1, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(Lnet/minecraft/client/renderer/RenderType;IIIII)V"))
    private void homelab$barBackground(GuiGraphics gui, RenderType type, int x, int y,
                                        int right, int bottom, int color) {
        if (!HudBatch.enabled || managed || gui != (Object)this || gui.getClass() != GuiGraphics.class
                || type != RenderType.guiOverlay() || type.sortOnUpload() || !type.canConsolidateConsecutiveGeometry()
                || color != 0xff000000 || right - x != 13 || bottom - y != 2
                || !(gui.bufferSource() instanceof HudBarState state) || !state.homelab$emptyBuffers()) {
            gui.fill(type, x, y, right, bottom, color);
            return;
        }
        managed = true;
        try {
            gui.fill(type, x, y, right, bottom, color);
        } finally {
            managed = false;
        }
        if (!homelab$reportedBar) {
            homelab$reportedBar = true;
            if ("1".equals(System.getenv("HOMELAB_PROFILE")))
                System.err.println("[HudBar] batching adjacent durability quads");
        }
    }
}
