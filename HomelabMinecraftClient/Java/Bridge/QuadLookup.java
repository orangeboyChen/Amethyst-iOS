// System-loader bridge. The caller supplies all state for this reload.
public final class QuadLookup {
    private QuadLookup() {}
    public static native int slot(int[] table, int[] data, float[] geometry, int[] attributes);
}
