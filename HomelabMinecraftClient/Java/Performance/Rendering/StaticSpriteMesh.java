package com.nowcent.homelab.minecraftclient.performance;

import net.createmod.catnip.render.SpriteShiftEntry;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

// One remapped copy per small immutable Catnip mesh. A factory panel
// can draw the same segment many times with different lights and colors.
public final class StaticSpriteMesh {
    private SpriteShiftEntry entry;
    private SuperByteBuffer.SpriteShiftFunc pending;
    private TextureAtlasSprite source, target;
    private int[] template, shifted;

    public void capture(SpriteShiftEntry shift, SuperByteBuffer.SpriteShiftFunc callback) {
        if (entry != shift) {
            entry = shift;
            template = shifted = null;
            source = target = null;
        }
        pending = callback;
    }

    public int[] resolve(int[] data, SuperByteBuffer.SpriteShiftFunc callback) {
        // A subsequent scrolling or sheet shift replaces the original callback.
        if (callback == null || pending != callback) return null;
        pending = null;
        TextureAtlasSprite from = entry.getOriginal(), to = entry.getTarget();
        if (from == null || to == null || from.getClass() != TextureAtlasSprite.class
                || to.getClass() != TextureAtlasSprite.class) return null;
        if (template == data && source == from && target == to) return shifted;

        // Run the real callback once to preserve atlas scaling and rounding.
        // UVs stay valid while the sprite animates in its fixed atlas slot.
        int[] copy = data.clone();
        var out = new SuperByteBuffer.ShiftOutput();
        for (int i = 0; i < data.length; i += 9) {
            callback.shift(Float.intBitsToFloat(data[i+4]), Float.intBitsToFloat(data[i+5]), out);
            copy[i+4] = Float.floatToRawIntBits(out.u);
            copy[i+5] = Float.floatToRawIntBits(out.v);
        }
        source = from;
        target = to;
        template = data;
        return shifted = copy;
    }
}
