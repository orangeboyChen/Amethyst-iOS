import java.nio.ByteBuffer;

public final class MeshBatch {
    private MeshBatch() {}
    public static native int retainTemplate(int[] vertices);
    public static native long allocate(int bytes);
    public static native boolean release(long address);
    public static native boolean geometry(int[] commands, int count, float[] params, int floats,
                                          int[] vertices, int words, ByteBuffer target);
    public static native boolean transform(int[] vertices, float[] state, int light,
                                           int overlay, int stride, ByteBuffer output);
}
