import com.nowcent.homelab.minecraftclient.performance.CreateMeshState;
import java.nio.ByteBuffer;
import java.util.Random;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class WheelCheck {
    public static void main(String[] args) {
        System.load(args[0]);
        var identity = new Matrix3f();
        for (int i=0; i<9; ++i) {
            for (float v : new float[]{0f,-0f,1f,-1f,Float.NaN,Float.MIN_VALUE,Float.POSITIVE_INFINITY}) {
                var changed = new Matrix3f().set(i/3,i%3,v);
                if (CreateMeshState.unit(changed) != changed.equals(identity))
                    throw new AssertionError("Identity mismatch at " + i + " for " + v);
            }
        }
        System.out.println("PASS 63 normal matrix identity checks including signed zero");
        var state = new CreateMeshState();
        var lights = new Vector3f[]{ new Vector3f(.2f,1,-.7f), new Vector3f(-.4f,1,.5f) };
        var r = new Random(71);
        int[] vertices = new int[128 * 9];
        for (int i = 0; i < vertices.length; i += 9) {
            for (int j = 0; j < 3; j++) vertices[i+j] = Float.floatToRawIntBits(r.nextFloat());
            vertices[i+3] = r.nextInt();
            vertices[i+4] = Float.floatToRawIntBits(r.nextFloat());
            vertices[i+5] = Float.floatToRawIntBits(r.nextFloat());
            vertices[i+6] = 7;
            vertices[i+7] = 0xf00010;
            vertices[i+8] = (i % 2 == 0) ? 127 : 0x7f00;
        }
        int[] lengths = {0, 1, 4, 128};
        int bytes = 0;
        for (int i=0; i<512; i++) {
            if (i == 130) lights[0].x = 0f;
            if (i == 200) lights[0].x = -0f;
            if (i == 250) lights[1] = new Vector3f(lights[1]);
            if (i == 320) lights[1].set(.4f, -.6f, 1f);
            var model = new Matrix4f().translate(.2f, 7f, -.8f).rotateX(.031f*i);
            var normal = new Matrix3f().rotateY(-.09f*i);
            int[] swaps = new int[lengths[(i/2)%4]];
            for (int j = 0; j < swaps.length; j++) swaps[j] = j;
            float red = r.nextFloat(), green = r.nextFloat(), blue = r.nextFloat(), alpha = r.nextFloat();
            boolean invert = (i & 8) != 0;
            float[] packed = state.prepare(model, normal, lights, red, green, blue, alpha, invert, swaps);
            int n = 37 + swaps.length;
            float[] ref = new float[n];
            model.get(ref);
            normal.get(ref, 16);
            for (int j=0; j<2; j++) {
                var v = new Vector3f().set(lights[j]).normalize();
                ref[25+j*3] = v.x;
                ref[26+j*3] = v.y;
                ref[27+j*3] = v.z;
            }
            ref[31]=red; ref[32]=green; ref[33]=blue; ref[34]=alpha;
            ref[35]=invert ? -1 : 1; ref[36]=swaps.length;
            for (int j=0; j<swaps.length; j++) ref[37+j]=swaps[j];
            for (int j=0; j<n; j++)
                if (Float.floatToRawIntBits(ref[j]) != Float.floatToRawIntBits(packed[j]))
                    throw new AssertionError("state " + i + " word " + j);
            int stride = i%2==0 ? 32 : 36;
            int[] jobs = {0,0,128,0,0,i%3==0 ? -1 : 0xb00020,i%7==0 ? -1 : 17,stride};
            var expected = ByteBuffer.allocateDirect(128*stride);
            var actual = ByteBuffer.allocateDirect(128*stride);
            if (!MeshBatch.geometry(jobs,1,ref,n,vertices,vertices.length,expected)
                || !MeshBatch.geometry(jobs,1,packed,n,vertices,vertices.length,actual)
                || actual.mismatch(expected) != -1) throw new AssertionError("mesh " + i);
            // Compare all four native paths with the exact matrices that
            // Catnip would hand to the original writer.
            int mode = 1 + (i/8)%4;
            Matrix4f parent = new Matrix4f(), local = new Matrix4f();
            if (mode != 1) parent.translate(.75f, -2.5f, 9.5f);
            if (mode == 4) parent.rotateXYZ(.012f*i,.33f,-.73f).scale(1.25f,2f,.1f);
            if (mode != 2) local.translate(.15f*i,.312f,-7f).rotateZ(.3f*i).scale(-2f,.5f,1f);
            var secondary = new Matrix3f().rotateXYZ(.071f*i,.91f,-.12f).scale(.5f,1f,2f);
            if (CreateMeshState.mode(parent, local) != mode) throw new AssertionError("mode " + i);
            int tail = n + ((i & 4) == 0 ? 0 : 6);
            float[] raw = java.util.Arrays.copyOf(ref, tail+25);
            parent.get(raw);
            local.get(raw,tail);
            secondary.get(raw,tail+16);
            if (tail != n) {
                jobs[7] |= 64;
                for (int k=n; k<tail; k++) raw[k] = r.nextFloat();
            }
            float[] wanted = java.util.Arrays.copyOf(raw, tail);
            new Matrix4f(parent).mul(local).get(wanted);
            new Matrix3f(normal).mul(secondary).get(wanted,16);
            if (!MeshBatch.geometry(jobs,1,wanted,tail,vertices,vertices.length,expected))
                throw new AssertionError("baseline");
            jobs[7] |= mode << 7;
            if (!MeshBatch.geometry(jobs,1,raw,raw.length,vertices,vertices.length,actual)
                || actual.mismatch(expected) != -1)
                throw new AssertionError("native pose " + i + " byte " + actual.mismatch(expected));
            if (MeshBatch.geometry(jobs,1,raw,raw.length-1,vertices,vertices.length,actual))
                throw new AssertionError("truncated pose");
            if (i < 16) {
                int[] pair = java.util.Arrays.copyOf(jobs,16);
                System.arraycopy(jobs,0,pair,8,8);
                pair[9] = actual.capacity();
                pair[11] = raw.length;
                var twice = ByteBuffer.allocateDirect(actual.capacity()*2);
                float[] inputs = java.util.Arrays.copyOf(raw,raw.length*2);
                System.arraycopy(raw,0,inputs,raw.length,raw.length);
                if (!MeshBatch.geometry(pair,2,inputs,inputs.length,vertices,vertices.length,twice)
                    || twice.slice(0,actual.capacity()).mismatch(expected) != -1
                    || twice.slice(actual.capacity(),actual.capacity()).mismatch(expected) != -1)
                    throw new AssertionError("multi-draw pose");
                pair[11] = 36;
                if (MeshBatch.geometry(pair,2,inputs,inputs.length,vertices,vertices.length,twice))
                    throw new AssertionError("overlapping state");
            }
            // Modes 5–7 now carry centered X/Y/Z rotations (NativePoseCheck).
            // Set the first unknown mode while preserving stride and UV flags.
            jobs[7] = (jobs[7] & 127) | (8 << 7);
            if (MeshBatch.geometry(jobs,1,raw,raw.length,vertices,vertices.length,actual))
                throw new AssertionError("unknown pose");
            bytes += actual.capacity();
        }
        if (CreateMeshState.mode(new Matrix4f().perspective(1,1,.1f,100),new Matrix4f()) != 0)
            throw new AssertionError("perspective");
        System.out.println("PASS 512 native affine and normal transforms vs JOML, UV offsets and invalid descriptors");
        if (state.normalizations() != 5) throw new AssertionError("stale or duplicate lighting");
        System.out.println("PASS 512 mesh states, " + bytes + " JNI bytes, 1024 -> 5 normalizations");
    }
}
