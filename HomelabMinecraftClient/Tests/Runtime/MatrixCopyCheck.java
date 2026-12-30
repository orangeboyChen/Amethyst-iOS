import org.joml.Matrix4f;
import org.joml.Matrix3f;
import java.util.Arrays;
import java.util.Random;

// Synthetic pose copy workload on the bundled runtime. Independent
// verification also exercises subclass dispatch and property transfer.
public final class MatrixCopyCheck {
    private static void require(boolean ok) { if (!ok) throw new AssertionError(); }

    static class Custom4 extends Matrix4f {
        @Override public float m00() { return 77.25f; }
    }
    static class Custom3 extends Matrix3f {
        @Override public float m00() { return -1.25f; }
    }

    public static void main(String[] args) {
        float[] data = new float[25], out = new float[25];
        Random r = new Random(70);
        var a = new Matrix4f();
        var b = new Matrix3f();
        var dst = new Matrix4f();
        var norm = new Matrix3f();
        for (int t=0; t<1024; ++t) {
            for (int i=0;i<25;i++) data[i]=Float.intBitsToFloat(r.nextInt());
            data[t%25] = -0f;
            a.set(data);
            b.set(Arrays.copyOfRange(data,16,25));
            dst.set(a).get(out);
            norm.set(b).get(out,16);
            require(dst.properties()==a.properties());
            for (int j=0;j<25;j++) require(Float.floatToRawIntBits(data[j])==Float.floatToRawIntBits(out[j]));
        }
        require(dst.set(new Custom4()).m00() == 77.25f);
        require(norm.set(new Custom3()).m00() == -1.25f);
        require(new Custom4().get(out,1)[1] == 77.25f);
        require(new Custom3().get(out)[0] == -1.25f);
        a.identity().translate(.5f,1,-1);
        b.identity().rotateY(.31f);
        require(dst.set(a).properties()==a.properties());
        require(dst.set(dst).equals(a));
        long[] times = new long[21];
        for (int k=-2;k<times.length;k++) {
            long start = System.nanoTime();
            for (int i=0;i<1024;i++) {
                dst.set(a).get(out);
                norm.set(b).get(out,16);
            }
            if (k>=0) times[k]=System.nanoTime()-start;
            require(out[12]==.5f && out[16]==b.m00());
        }
        Arrays.sort(times);
        System.out.println("PASS 1024 matrix pairs, raw floats, subclass dispatch, median "+times[10]/1000+" us");
    }
}
