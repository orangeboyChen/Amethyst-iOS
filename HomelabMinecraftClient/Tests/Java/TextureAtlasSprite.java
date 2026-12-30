package net.minecraft.client.renderer.texture;
public class TextureAtlasSprite {
    private final float u, v;
    public TextureAtlasSprite(float u, float v) { this.u = u; this.v = v; }
    public float uvShrinkRatio() { return .0625f; }
    public float getU0() { return u; }
    public float getV0() { return v; }
    public float getU1() { return u + (u > .5f ? .1875f : .025f); }
    public float getV1() { return v + (v > .5f ? .0375f : .0625f); }
    public float getU(float t) { return u + (getU1() - u) * t; }
    public float getV(float t) { return v + (getV1() - v) * t; }
}
