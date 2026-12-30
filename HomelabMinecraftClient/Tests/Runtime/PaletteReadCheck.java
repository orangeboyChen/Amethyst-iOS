import com.nowcent.homelab.minecraftclient.performance.EntityFastPalette;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.core.IdMapper;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;

// Both variants read live storage. Model the extra snapshot and guards of
// the redirect so the timings do not assume a free cache lookup.
final class PaletteReadCheck {
    private record Data(BitStorage storage, Palette<Object> palette) {}
    private volatile Data current;
    private volatile EntityFastPalette<Object> view;

    private Object baseline(int i) {
        Data d = current;
        return d.palette.valueFor(d.storage.get(i));
    }
    private Object fast(int i) {
        if (i < 0 || i >= 4096) return baseline(i);
        Data d = current;
        var v = view;
        if (v == null || v.source != d)
            view = v = EntityFastPalette.create(d,d.storage,d.palette);
        return v.read(i);
    }

    private long time(Object[] result, boolean batch) {
        long start = System.nanoTime();
        for (int i=0; i<result.length; i++) {
            int index = (i*997)&4095;
            result[i] = batch ? fast(index) : baseline(index);
        }
        return System.nanoTime()-start;
    }

    void run() {
        var ids = new IdMapper<Object>();
        var values = new ArrayList<Object>();
        for (int i=0; i<16; ++i) {
            Object value = new Object();
            values.add(value);
            ids.add(value);
        }
        var palette = LinearPalette.create(4,ids,null,values);
        Object[] a = new Object[16384], b = new Object[16384];
        long[] old = new long[15], packed = new long[15];
        for (int k=-2; k<old.length; ++k) {
            if ((k&3)==0 || current==null)
                current = new Data(new SimpleBitStorage(6,4096),palette);
            for (int i=0;i<4096;i++) current.storage.set(i,(i+k)&15);
            boolean reverse = (k&1)!=0;
            long x = time(reverse ? b : a,reverse);
            long y = time(reverse ? a : b,!reverse);
            if (!Arrays.equals(a,b)) throw new AssertionError("stale palette");
            if (k>=0) {
                old[k] = reverse ? y : x;
                packed[k] = reverse ? x : y;
            }
        }
        Arrays.sort(old);
        Arrays.sort(packed);
        System.out.println("PASS Zero 16384 palette reads, median standard "+old[7]/1000+
            " us, packed "+packed[7]/1000+" us");
    }
}
