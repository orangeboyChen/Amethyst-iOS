import java.nio.ByteBuffer;

public final class QuadSort {
    private QuadSort() {}
    public static native boolean sort(ByteBuffer vertices, int vertexCount, int stride,
                                      int indexSize, boolean orthographic, ByteBuffer indices);
}
