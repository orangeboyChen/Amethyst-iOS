import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

class MeshCheck {
    private static int bits(float x) { return Float.floatToIntBits(x); }

    public static void main(String[] args) {
        System.load(args[0]);
        float[] state = new float[165];
        state[0] = state[5] = state[10] = state[15] = 1;
        state[12] = -3;
        state[13] = 4;
        state[14] = 2;
        state[17] = 1;
        state[19] = -1;
        state[24] = 1;
        state[26] = 1;
        state[30] = -1;
        Arrays.fill(state, 31, 35, 1f);
        int[] data = {bits(1), bits(2), bits(3), 0xff804020, bits(.5f), bits(.75f), 4, 0x3000d0, 127,
                      bits(-1), 0, 0, 0xffffffff, 0, 0, 6, 0xf00010, 0x7f00};
        int[] original = data.clone();
        ByteBuffer out = ByteBuffer.allocateDirect(72).order(ByteOrder.nativeOrder());
        if (!MeshBatch.transform(data, state, 0xb00020, 7, 36, out)) throw new AssertionError();
        int[] expected = {bits(-2), bits(6), bits(5), 0xff804020, bits(.5f), bits(.75f), 7, 0xb000d0, 0x7f00,
                          bits(-4), bits(4), bits(2), 0xff666666, 0, 0, 7, 0xf00020, 0x81};
        for (int i = 0; i < expected.length; i++)
            if (out.getInt(i*4) != expected[i]) throw new AssertionError("Word " + i);
        if (!Arrays.equals(data, original) || !MeshBatch.transform(data, state, -1, -1, 36, out)
                || out.getInt(24) != 4 || out.getInt(28) != data[7]
                || MeshBatch.transform(data, state, -1, -1, 36, ByteBuffer.allocateDirect(71))
                || MeshBatch.transform(data, state, -1, -1, 36, ByteBuffer.allocate(72))
                || MeshBatch.transform(new int[8], state, -1, -1, 36, out)
                || MeshBatch.transform(data, new float[34], -1, -1, 36, out)) throw new AssertionError();
        ByteBuffer block = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
        if (!MeshBatch.transform(data, state, 0xb00020, 7, 32, block)
                || MeshBatch.transform(data, state, -1, -1, 33, out)
                || MeshBatch.transform(data, state, -1, -1, 36, block)) throw new AssertionError();
        for (int i = 0; i < 16; i++) {
            int word = i / 8 * 9 + i % 8 + (i % 8 >= 6 ? 1 : 0);
            if (block.getInt(4 * i) != expected[word]) throw new AssertionError("Block word " + i);
        }
        state[35] = 1;
        state[36] = 1;
        state[37] = 1;
        if (!MeshBatch.transform(data, state, -1, -1, 36, out) || out.getInt(48) != 0xffffffff)
            throw new AssertionError("Flat lighting");
        state[36] = 0;
        int[] large = new int[16384 * 9];
        for (int i = 0; i < large.length; i += data.length)
            System.arraycopy(data, 0, large, i, data.length);
        ByteBuffer parallel = ByteBuffer.allocateDirect(large.length * 4).order(ByteOrder.nativeOrder());
        if (!MeshBatch.transform(large, state, 0xb00020, 7, 36, parallel)) throw new AssertionError();
        for (int i = 0; i < large.length; i++)
            if (parallel.getInt(i*4) != expected[i % expected.length]) throw new AssertionError("Parallel word " + i);
        state[36] = 2;
        state[37] = 4095;
        state[38] = 12289;
        if (!MeshBatch.transform(large, state, 0xb00020, 7, 36, parallel)) throw new AssertionError();
        for (int vertex = 1; vertex < 16384; vertex += 2) {
            int color = vertex >= 4095 && vertex < 12289 ? 0xffffffff : 0xff666666;
            if (parallel.getInt(vertex * 36 + 12) != color) throw new AssertionError("Shade " + vertex);
        }
        if (!MeshBatch.transform(large, state, 0xb00020, 7, 32, parallel)) throw new AssertionError();
        for (int i = 0; i < 16384; i++)
            if (parallel.getInt(i * 32 + 28) != expected[i % 2 * 9 + 8])
                throw new AssertionError("Block slice " + i);
        System.out.println("PASS mesh positions, normals, diffuse color, UV, light, overlay and buffer bounds");
    }
}
