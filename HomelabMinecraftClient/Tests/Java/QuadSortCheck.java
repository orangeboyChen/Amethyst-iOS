import java.nio.*;
import java.util.Random;
import net.caffeinemc.mods.sodium.client.util.sorting.VertexSorters;
import org.joml.Vector3f;

public final class QuadSortCheck {
    static final Random random = new Random(77181);
    static void check(int count, int width, int stride, boolean ortho) {
        ByteBuffer input = ByteBuffer.allocateDirect(count * 4 * stride).order(ByteOrder.nativeOrder());
        ByteBuffer output = ByteBuffer.allocateDirect(count * 6 * width + 1).order(ByteOrder.nativeOrder());
        output.put(output.capacity()-1, (byte)77);
        Vector3f[] centers = new Vector3f[count];
        for (int i = 0; i < count; ++i) {
            int p = i * 4 * stride;
            for (int j = 0; j < 4; ++j) {
                int offset = p + stride*j;
                for (int k = 0; k < 12; k += 4)
                    input.putFloat(offset + k, i % 5 == 0 ? 0f : random.nextFloat()*200-100);
            }
            int q = p + stride * 2;
            centers[i] = new Vector3f((input.getFloat(p) + input.getFloat(q)) * .5f,
                (input.getFloat(p+4) + input.getFloat(q+4)) * .5f,
                (input.getFloat(p+8) + input.getFloat(q+8)) * .5f);
        }
        int[] order = (ortho ? VertexSorters.orthographicZ() : VertexSorters.distance(0,0,0)).sort(centers);
        if (!QuadSort.sort(input, count*4, stride, width, ortho, output)) throw new AssertionError();
        int[] corners = {0,1,2,2,3,0};
        for (int quad : order) for (int corner : corners) {
            int value = width == 2 ? Short.toUnsignedInt(output.getShort()) : output.getInt();
            if (value != quad*4 + corner) throw new AssertionError(count + " " + quad + " " + value);
        }
        if (output.get() != 77) throw new AssertionError();
    }
    public static void main(String[] args) {
        System.load(args[0]);
        for (boolean ortho : new boolean[] {false,true}) {
            for (int n : new int[] {1,2,31,32,33,79,80,81,130,4096,16384}) {
                check(n, 2, 36, ortho);
                check(n, 4, 12, ortho);
            }
            check(17000, 4, 48, ortho);
            if (ortho) for (int stride : new int[]{16, 20, 24, 28, 32, 36})
                for (int count : new int[]{1, 8, 64, 80, 81, 128}) check(count, 2, stride, true);
        }
        ByteBuffer in = ByteBuffer.allocateDirect(48), out = ByteBuffer.allocateDirect(12);
        if (QuadSort.sort(in,4,12,4,false,out) || QuadSort.sort(in,3,12,2,false,out)
            || QuadSort.sort(in,4,16,2,false,out) || QuadSort.sort(in,4,8,2,false,out)
            || QuadSort.sort(in,4,12,1,false,out) || QuadSort.sort(ByteBuffer.allocate(48),4,12,2,false,out))
            throw new AssertionError("unsafe input accepted");
        System.out.println("82 Iris and HUD quad meshes matched Sodium, invalid buffers rejected");
    }
}
