import java.nio.*;
import java.util.Random;
import net.minecraft.world.level.material.MapColor;

public class MapPixelsCheck {
    public static void main(String[] args) {
        System.load(args[0]);
        var indices = new byte[16384];
        var palette = new int[256];
        var output = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
        var random = new Random(445);
        for (int trial=0; trial<32; trial++) {
            random.nextBytes(indices);
            for (int i=0; i<256; i++) palette[i] = trial == 0 ?
                MapColor.getColorFromPackedId((byte)i) : random.nextInt();
            if (!LightGrid.map(indices,palette,output)) throw new AssertionError("map rejected");
            for (int i=0; i<16384; i++) {
                int expected = trial == 0 ? MapColor.getColorFromPackedId(indices[i]) : palette[indices[i]&255];
                if (output.getInt(4*i) != expected) throw new AssertionError("pixel "+i);
            }
        }
        if (LightGrid.map(indices,new int[255],output) || LightGrid.map(new byte[42],palette,output) ||
            LightGrid.map(indices,palette,ByteBuffer.allocate(65536)) ||
            LightGrid.map(indices,palette,ByteBuffer.allocateDirect(65535))) throw new AssertionError("bad input");
        System.out.println("PASS 524288 map pixels, vanilla and live palettes, JNI bounds");
    }
}
