import java.nio.ByteBuffer;

public final class LightGrid {
    public static native boolean section(byte[] sky, int skyDefault, byte[] block, int blockDefault, int[] packed);
    public static native boolean map(byte[] indices, int[] palette, ByteBuffer pixels);
    public static native boolean fill(float[] inputs, ByteBuffer pixels);
}
