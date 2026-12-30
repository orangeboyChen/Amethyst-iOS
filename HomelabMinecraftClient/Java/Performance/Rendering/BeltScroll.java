package com.nowcent.homelab.minecraftclient.performance;

import net.createmod.catnip.render.SpriteShiftEntry;
import net.createmod.catnip.render.SuperByteBuffer.SpriteShiftFunc;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

// Keep the original callback for writers that cannot use the native batch.
// Catnip clears this wrapper on reset and replaces it on any other UV shift.
public final class BeltScroll implements SpriteShiftFunc {
    private final SpriteShiftFunc original;
    private final SpriteShiftEntry entry;
    private final float u, v;

    public BeltScroll(SpriteShiftFunc original, SpriteShiftEntry entry, float u, float v) {
        this.original = original;
        this.entry = entry;
        this.u = u;
        this.v = v;
    }

    @Override
    public void shift(float x, float y, Output output) {
        original.shift(x, y, output);
    }

    public boolean pack(float[] scroll) {
        // Resolve the live atlas at draw time. Custom sprites can implement
        // dynamic getters and must still receive every vertex.
        TextureAtlasSprite from = entry.getOriginal(), to = entry.getTarget();
        if (from == null || to == null || from.getClass() != TextureAtlasSprite.class
                || to.getClass() != TextureAtlasSprite.class) return false;
        scroll[0] = from.getU0();
        scroll[1] = from.getV0();
        scroll[2] = to.getU0();
        scroll[3] = to.getV0();
        scroll[4] = u;
        scroll[5] = v;
        return true;
    }
}
