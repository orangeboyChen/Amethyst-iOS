// Loaded by the launcher class loader before NeoForge creates its module layer.
public final class MetalFrame {
    public static native void terrain(int phase, int buffer);
    public static native boolean hidden(float[] matrices, float x, float y, float z, float radius);
    public static native boolean atlas(int texture, java.nio.ByteBuffer pixels, int[] regions, int count);
    private MetalFrame() {}
    public static native boolean frame(int color, int framebuffer, int width, int height, boolean present);
}
