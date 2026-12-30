import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class GeometryCheck {
    public static void main(String[] args) {
        System.load(args[0]);
        ByteBuffer out = ByteBuffer.allocateDirect(288).order(ByteOrder.nativeOrder());
        int[] jobs = {2,4,4,0,0,123,456,0, 3,128,4,26,0,345,678,0xff112233};
        float[] state = new float[56];
        state[0] = state[5] = state[26] = state[31] = state[42] = 1;
        state[16] = 2; state[19] = 3;
        state[51] = .25f; state[53] = .5f;
        int[] data = new int[36];
        data[4] = Float.floatToIntBits(.5f);
        data[8] = 127;
        out.putInt(0, 987).putInt(124, 876).putInt(272, 765);
        if (!MeshBatch.geometry(jobs,2,state,56,data,36,out)
                || out.getInt(0)!=987 || out.getInt(124)!=876 || out.getInt(272)!=765
                || out.getFloat(4)!=2 || out.getFloat(36)!=3 || out.getInt(16)!=456 || out.getInt(28)!=123
                || out.getInt(140)!=0xff112233 || out.getFloat(144)!=.5f || out.getInt(152)!=678
                || out.getInt(156)!=345 || out.getInt(160)!=127)
            throw new AssertionError("Layout or guard mismatch");
        out.putInt(4, 777);
        for (int[] invalid : new int[][]{{8,5},{9,112},{9,148},{10,3},{11,27},{12,1},{2,8},{1,-4}}) {
            int index = invalid[0], saved = jobs[index];
            jobs[index] = invalid[1];
            if (MeshBatch.geometry(jobs,2,state,56,data,36,out) || out.getInt(4)!=777)
                throw new AssertionError("Invalid range wrote output at field " + index);
            jobs[index] = saved;
        }
        if (MeshBatch.geometry(jobs,2,state,56,data,36,ByteBuffer.allocate(288))
                || MeshBatch.geometry(jobs,3,state,56,data,36,out)) throw new AssertionError();
        System.out.println("PASS JNI geometry layouts, bounds, guard gaps and atomic rejection");
    }
}
