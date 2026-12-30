import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.caffeinemc.mods.sodium.api.util.ColorMixer;

final class ItemTintCheck {
    public static void main(String[] args) {
        System.load(args[0]);
        // 256 tinted faces per batch. All 65,536 channel combinations,
        // with distinct red, green, blue and alpha values on the four corners.
        int[] commands = {1, 0, 1024, 0, 0, 0, 0, 3};
        int[] data = new int[256*34];
        float[] state = new float[25];
        state[0]=state[5]=state[10]=state[15]=state[16]=state[20]=state[24]=1;
        ByteBuffer out = ByteBuffer.allocateDirect(1024*36).order(ByteOrder.nativeOrder());
        for (int i=0;i<256;i++) {
            for (int j=0;j<256;j++) {
                data[j*34+33] = (j*0x01010101)^0xff00aa55;
                data[j*34+32] = 127;
                for (int k=0;k<4;k++)
                    data[j*34+k*8+3] = (i*0x01010101)^(k*0x12345678);
            }
            for (int flags=2;flags<=3;flags++) {
                commands[7]=flags;
                if (!MeshBatch.geometry(commands,1,state,25,data,data.length,out))
                    throw new AssertionError("Item batch rejected");
                for (int j=0;j<256;j++) for (int k=0;k<4;k++) {
                    int tint = data[j*34+33];
                    int expected = flags==2 ? tint : ColorMixer.mulComponentWise(tint,data[j*34+k*8+3]);
                    if (out.getInt((j*4+k)*36+12) != expected)
                        throw new AssertionError("Tint mismatch at " + i + "," + j + "," + k);
                }
            }
        }
        if (MeshBatch.geometry(commands,1,state,25,data,data.length-1,out))
            throw new AssertionError("Truncated tint accepted");
        System.out.println("PASS 524288 vertex colors against Sodium and truncated input rejection");
    }
}
