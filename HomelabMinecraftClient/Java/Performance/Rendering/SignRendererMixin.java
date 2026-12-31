package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.SignLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.SignRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.entity.SignText;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value = SignRenderer.class, remap = false)
abstract class SignRendererMixin {
    @Shadow @Final private Font font;
    @Unique private final SignLayout homelab$layout = new SignLayout();
    @Unique private static final boolean homelab$profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private int homelab$faces, homelab$linesSkipped, homelab$widthHits;

    @Inject(method = "renderSignText", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$emptyFace(BlockPos pos, SignText text, PoseStack pose, MultiBufferSource buffers,
                                  int light, int lineHeight, int maxWidth, boolean front, CallbackInfo ci) {
        if (!HudBatch.enabled || font.getClass() != Font.class || text.getClass() != SignText.class) return;
        var access = (SignTextAccess)text;
        if (!SignLayout.blank(access.homelab$lines(), access.homelab$filtered(),
                Minecraft.getInstance().isTextFilteringEnabled())) return;
        if (homelab$profile && ++homelab$faces % 500 == 0)
            System.err.println("[Sign] empty faces=" + homelab$faces + " empty lines=" + homelab$linesSkipped
                + " width hits=" + homelab$widthHits);
        ci.cancel();
    }

    // Remember only widths of vanilla, unstyled literal lines produced by
    // this renderer. No glyphs, colors, transforms or filtering state persist.
    @Inject(method = "lambda$renderSignText$2", at = @At("RETURN"), require = 1)
    private void homelab$measure(int maxWidth, Component message, CallbackInfoReturnable<FormattedCharSequence> ci) {
        var line = ci.getReturnValue();
        if (HudBatch.enabled && font.getClass() == Font.class && line != FormattedCharSequence.EMPTY
                && SignLayout.literal(message)) homelab$layout.remember(line, font.width(line));
    }

    @Redirect(method = "renderSignText", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/util/FormattedCharSequence;)I"), require = 1)
    private int homelab$width(Font renderer, FormattedCharSequence line) {
        if (HudBatch.enabled && renderer.getClass() == Font.class) {
            if (line == FormattedCharSequence.EMPTY) {
                if (homelab$profile) homelab$linesSkipped++;
                return 0;
            }
            Integer width = homelab$layout.width(line);
            if (width != null) {
                if (homelab$profile) homelab$widthHits++;
                return width;
            }
        }
        return renderer.width(line);
    }

    @Redirect(method = "renderSignText", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/gui/Font;drawInBatch(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I"), require = 1)
    private int homelab$draw(Font renderer, FormattedCharSequence line, float x, float y, int color,
                             boolean shadow, Matrix4f matrix, MultiBufferSource buffers, Font.DisplayMode mode,
                             int background, int light) {
        if (HudBatch.enabled && line == FormattedCharSequence.EMPTY && background == 0
                && !shadow && renderer.getClass() == Font.class) return (int)x;
        return renderer.drawInBatch(line, x, y, color, shadow, matrix, buffers, mode, background, light);
    }

    @Redirect(method = "renderSignText", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/gui/Font;drawInBatch8xOutline(Lnet/minecraft/util/FormattedCharSequence;FFIILorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"), require = 1)
    private void homelab$outline(Font renderer, FormattedCharSequence line, float x, float y, int color,
                                int outline, Matrix4f matrix, MultiBufferSource buffers, int light) {
        if (HudBatch.enabled && line == FormattedCharSequence.EMPTY && renderer.getClass() == Font.class) return;
        renderer.drawInBatch8xOutline(line, x, y, color, outline, matrix, buffers, light);
    }
}
