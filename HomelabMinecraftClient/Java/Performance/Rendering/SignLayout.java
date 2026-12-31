package com.nowcent.homelab.minecraftclient.performance;

import java.util.IdentityHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.util.FormattedCharSequence;

public final class SignLayout {
    private static volatile int generation;
    private int version = generation;
    private final IdentityHashMap<FormattedCharSequence, Integer> widths = new IdentityHashMap<>();

    public static void invalidate() { generation++; }

    // Only the actual EMPTY sentinel is known to produce no glyphs or
    // decorations. Spaces, zero-width glyphs and custom sequences still draw.
    public static boolean blank(FormattedCharSequence[] lines, boolean cachedFilter, boolean activeFilter) {
        if (lines == null || lines.length != 4 || cachedFilter != activeFilter) return false;
        for (var line : lines) if (line != FormattedCharSequence.EMPTY) return false;
        return true;
    }

    public static boolean literal(Component message) {
        return message.getClass() == MutableComponent.class && message.getStyle() == Style.EMPTY
            && message.getSiblings().isEmpty()
            && message.getContents() instanceof PlainTextContents.LiteralContents value
            && value.text().indexOf('\u00a7') < 0;
    }

    public void remember(FormattedCharSequence line, int width) {
        if (version != generation || widths.size() >= 256) {
            widths.clear();
            version = generation;
        }
        widths.put(line, width);
    }

    public Integer width(FormattedCharSequence line) {
        return version == generation ? widths.get(line) : null;
    }
}
