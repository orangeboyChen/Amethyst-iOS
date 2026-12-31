// The static JNI bridge is owned by the launcher, outside the mod class loader.
public final class IngredientSearch {
    private IngredientSearch() {}
    public static native int match(char[] text, int[] ends, int count, String query, int[] hits);
}
