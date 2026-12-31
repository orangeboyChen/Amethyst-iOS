// The system class loader owns the statically linked JNI entry point.
public final class BiomeCorner {
    private BiomeCorner() {}
    public static native int nearest(long seed, int x, int y, int z);
    public static native boolean sample(double x, double y, double z, byte[] indices,
                                        double[] colors, int count, double[] output);
}
