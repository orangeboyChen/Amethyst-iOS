import java.nio.ByteBuffer;

public final class ModScanCompare {
    private ModScanCompare() {}
    public static native boolean equal(ByteBuffer left, ByteBuffer right);
}
