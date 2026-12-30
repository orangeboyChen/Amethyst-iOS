package com.nowcent.homelab.minecraftclient.performance;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.function.Consumer;
import mezz.jei.api.search.ISearchStorage;
import mezz.jei.api.search.ISearchStorageBuilder;

// JEI 19.76.1 uses escaped contains queries. Keep its identity semantics,
// including multiple matching aliases for a single ingredient.
public final class IngredientIndex<T> implements ISearchStorage<T> {
    private static final MethodHandle MATCH = lookup();
    private final IdentityHashMap<T, Boolean> elements = new IdentityHashMap<>();
    private final ArrayList<T> rows = new ArrayList<>();
    private char[] text = new char[1024];
    private int[] ends = new int[128];
    private int used;

    private static MethodHandle lookup() {
        if (Boolean.getBoolean("homelab.luceneSearch")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("IngredientSearch");
            var type = MethodType.methodType(int.class, char[].class, int[].class,
                int.class, String.class, int[].class);
            var match = MethodHandles.publicLookup().findStatic(bridge, "match", type);
            int[] hits = new int[2];
            int count = (int)match.invokeExact(new char[]{'a','b','c'}, new int[]{1,3}, 2, "bc", hits);
            if (count != 1 || hits[0] != 1) return null;
            System.err.println("[HOMELAB] native ingredient search ready");
            return match;
        } catch (Throwable unavailable) {
            System.err.println("[HOMELAB] using JEI search: " + unavailable.getClass().getSimpleName());
            return null;
        }
    }

    public static <T> ISearchStorageBuilder<T> builder() {
        if (MATCH == null) return null;
        return new ISearchStorageBuilder<T>() {
            private IngredientIndex<T> index = new IngredientIndex<>();
            private IngredientIndex<T> current() {
                if (index == null) throw new IllegalStateException("Search storage has already been built");
                return index;
            }
            public void put(String key, T value) { current().put(key, value); }
            public ISearchStorage<T> build() {
                var result = current();
                index = null;
                return result;
            }
        };
    }

    private static boolean tooLong(String key) {
        return key.length() > 10922 && key.getBytes(StandardCharsets.UTF_8).length > 32766;
    }

    public void put(String key, T value) {
        Objects.requireNonNull(key);
        elements.put(Objects.requireNonNull(value), Boolean.TRUE);
        if (tooLong(key)) return;
        int end = Math.addExact(used, key.length());
        if (end > text.length) text = Arrays.copyOf(text, Math.max(end, text.length * 2));
        if (rows.size() == ends.length) ends = Arrays.copyOf(ends, ends.length * 2);
        key.getChars(0, key.length(), text, used);
        ends[rows.size()] = used = end;
        rows.add(value);
    }

    public boolean supportsDeletion() { return true; }

    public boolean removeAll(Collection<T> values) {
        boolean changed = false;
        for (T value : values) changed |= elements.remove(value) != null;
        if (!changed) return true;
        int next = 0, offset = 0;
        used = 0;
        for (int i = 0; i < rows.size(); i++) {
            int end = ends[i];
            T value = rows.get(i);
            if (elements.containsKey(value)) {
                System.arraycopy(text, offset, text, used, end - offset);
                used += end - offset;
                ends[next] = used;
                rows.set(next++, value);
            }
            offset = end;
        }
        rows.subList(next, rows.size()).clear();
        return true;
    }

    public void getSearchResults(String query, Consumer<Collection<T>> consumer) {
        if (rows.isEmpty() || tooLong(query)) return;
        int[] hits = new int[rows.size()];
        int count;
        try {
            count = (int)MATCH.invokeExact(text, ends, rows.size(), query, hits);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException(failure);
        }
        if (count < 0) throw new IllegalStateException("Failed to scan ingredient text");
        if (count == 0) return;
        var result = new ArrayList<T>(count);
        for (int i = 0; i < count; i++) result.add(rows.get(hits[i]));
        consumer.accept(result);
    }

    public void getAllElements(Consumer<Collection<T>> consumer) {
        consumer.accept(Collections.unmodifiableSet(elements.keySet()));
    }

    public String statistics() { return "Native JEI keys=" + rows.size() + " chars=" + used; }
}
