import com.nowcent.homelab.minecraftclient.performance.ModFastOutline;
import java.lang.invoke.*;
import java.util.Random;
import net.minecraft.util.SimpleBitStorage;

public final class ModFastCheck {
    private static MethodHandle first;
    private static final SimpleBitStorage[] sections = new SimpleBitStorage[8];
    private static final byte[][] flags = new byte[8][];
    private static int checks;

    private static int section(int x, int y, int z) {
        return ((x>>4)&1) + (((y>>4)&1)<<1) + (((z>>4)&1)<<2);
    }

    private static int cell(int x, int y, int z) {
        return ((y&15)<<8) | ((z&15)<<4) | (x&15);
    }

    private static boolean clear(int x, int y, int z) {
        for (int cx=(x-1)>>4; cx<=(x+1)>>4; cx++)
            for (int cz=(z-1)>>4; cz<=(z+1)>>4; cz++)
                for (int cy=(y-1)>>4; cy<=(y+1)>>4; cy++) {
                    int i = section(cx<<4,cy<<4,cz<<4);
                    if (!ModFastOutline.clear(first, sections[i].getRaw(), sections[i].getBits(),
                            flags[i], x-(cx<<4), y-(cy<<4), z-(cz<<4))) return false;
                }
        return true;
    }

    private static void check(int x, int y, int z) {
        boolean expected = true;
        for (int a=x-1; a<=x+1; a++)
            for (int b=y-1; b<=y+1; b++)
                for (int c=z-1; c<=z+1; c++) {
                    int i = section(a,b,c);
                    if (flags[i][sections[i].get(cell(a,b,c))] != 0) expected = false;
                }
        if (clear(x,y,z) != expected) throw new AssertionError(x + " " + y + " " + z);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        first = MethodHandles.publicLookup().findStatic(CollisionScan.class, "first",
            MethodType.methodType(int.class, long[].class, int.class, byte[].class, int.class,
                int.class, int.class, int.class, int.class, int.class, int.class));
        var random = new Random(138);
        for (int bits=4; bits<=8; bits++) {
            for (int i=0; i<8; i++) {
                sections[i] = new SimpleBitStorage(bits,4096);
                flags[i] = new byte[1<<bits];
                flags[i][i+1] = 1;
            }
            // Every corner/edge of the 3^3 search and the entire padding
            // shell. Test add/remove without changing the palette or size.
            for (int center : new int[]{-17,-16,-15,-1,0,1,6,14,15,16}) {
                for (int a=center-2; a<=center+2; a++)
                    for (int b=center-2; b<=center+2; b++)
                        for (int c=center-2; c<=center+2; c++) {
                            int i = section(a,b,c);
                            sections[i].set(cell(a,b,c), i+1);
                            check(center,center,center);
                            sections[i].set(cell(a,b,c), 0);
                            check(center,center,center);
                        }
            }
            for (int n=0; n<5000; n++) {
                int i = random.nextInt(8);
                sections[i].set(random.nextInt(4096), random.nextBoolean() ? i+1 : 0);
                check(random.nextInt(160)-80, random.nextInt(160)-80, random.nextInt(160)-80);
            }
        }
        if (ModFastOutline.clear(first, new long[256], 4, new byte[0], 1,1,1) ||
                ModFastOutline.clear(first, new long[255], 4, new byte[1], 1,1,1))
            throw new AssertionError("Malformed storage accepted");
        System.out.println("PASS " + checks + " Create outline probes vs 27 live cells");
    }
}
