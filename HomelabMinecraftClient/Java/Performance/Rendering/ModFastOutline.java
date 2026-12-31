package com.nowcent.homelab.minecraftclient.performance;

import java.lang.invoke.MethodHandle;

public interface ModFastOutline {
    boolean homelab$noOutline(int x, int y, int z);

    // CollisionScan assigns bit 0 to interior cells only. The 5x5x5 padded
    // query therefore covers exactly the 27 cells checked by BigOutlines.
    static boolean clear(MethodHandle first, long[] words, int bits, byte[] flags, int x, int y, int z) {
        try {
            return (int)first.invokeExact(words, bits, flags, x-2, y-2, z-2, 5, 5, 5, 0) == 125;
        } catch (UnsatisfiedLinkError | Exception unavailable) {
            return false;
        } catch (Throwable failure) {
            if (failure instanceof Error error) throw error;
            return false;
        }
    }
}
