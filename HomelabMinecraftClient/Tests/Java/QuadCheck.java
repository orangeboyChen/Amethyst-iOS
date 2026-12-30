package com.nowcent.homelab.minecraftclient.performance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

// Run only in a temporary directory. The packaged cache must reject stale or
// incomplete records, including after a previous launch was interrupted.
public class QuadCheck {
    private static native int slot(int[] table, int[] data, float[] geometry, int[] attributes);

    private static void checkLookup(QuadCache.Store store, int[] words) {
        int[] attributes = new int[25];
        float[] geometry = new float[25];
        for (int i = 0; i < words.length; i++) {
            if (i == 10 || i >= 16 && i <= 20) attributes[i] = words[i];
            else geometry[i] = Float.intBitsToFloat(words[i]);
        }
        int actual = slot(store.table, store.data, geometry, attributes);
        int expected = store.slot(words);
        if (actual != (store.table[expected] == 0 ? -1 : expected))
            throw new AssertionError("Native lookup mismatch at " + expected);
    }

    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        Path file = Path.of("cache", "homelab-quad-v1.bin");
        var store = new QuadCache.Store();
        int[] first = new int[25], second = new int[25];
        second[0] = 1;
        second[1] = -31;
        if (Arrays.hashCode(first) != Arrays.hashCode(second)) throw new AssertionError("fixture");
        store.count = 2;
        System.arraycopy(second, 0, store.data, 58, 25);
        store.data[26] = 0x12345678;
        store.data[58 + 26] = 0x54321076;
        store.write();
        var loaded = QuadCache.Store.read();
        if (loaded.count != 2 || loaded.table[loaded.slot(first)] != 1 ||
            loaded.table[loaded.slot(second)] != 2 || loaded.data[26] != store.data[26] ||
            loaded.data[84] != store.data[84]) throw new AssertionError("collision or payload");
        checkLookup(loaded, first);
        checkLookup(loaded, second);
        int[] mixed = new int[25];
        for (int i = 0; i < mixed.length; i++) mixed[i] = i * 0x9e3779b9;
        mixed[0] = 0x80000000;
        System.arraycopy(mixed, 0, store.data, 116, 25);
        store.count = 3;
        store.table[store.slot(mixed)] = 3;
        checkLookup(store, mixed);
        for (int i = 0; i < mixed.length; i++) {
            mixed[i] ^= 1;
            checkLookup(store, mixed);
            mixed[i] ^= 1;
        }
        if (slot(store.table, store.data, new float[24], mixed) != -1)
            throw new AssertionError("Accepted a short key");
        store.count = 2;
        byte[] valid = Files.readAllBytes(file);
        for (int offset : new int[]{0, 64, valid.length - 1}) {
            byte[] corrupt = valid.clone();
            corrupt[offset] ^= 1;
            Files.write(file, corrupt);
            if (QuadCache.Store.read().count != 0) throw new AssertionError("corrupt " + offset);
        }
        Files.write(file, Arrays.copyOf(valid, valid.length - 1));
        if (QuadCache.Store.read().count != 0) throw new AssertionError("partial record");
        store.data[25] = 6;
        store.write();
        if (QuadCache.Store.read().count != 0) throw new AssertionError("invalid facing");
        System.out.println("PASS native quad lookup and cache round trip, collision, stale version, checksum, truncation and facing");
    }
}
