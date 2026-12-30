public final class CollisionScan {
    private CollisionScan() {}
    public static native int first(long[] raw, int bits, byte[] flags, int x, int y, int z,
                                    int width, int height, int depth, int start);
    public static native int contact(long[] raw, int bits, long[] shapes, int x, int y, int z,
                                     int w, int h, int d, double left, double feet, double back);
    public static native boolean floor(long[] raw, int bits, byte[] flags, int x, int y, int z,
                                        int width, int depth);
    public static native boolean dry(long[] raw, int bits, byte[] flags, int x, int y, int z,
                                      int width, int height, int depth);
}
