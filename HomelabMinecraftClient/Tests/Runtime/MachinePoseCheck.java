import com.nowcent.homelab.minecraftclient.performance.CreateMeshState;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// Replay identical meshes on the packaged Zero VM. Both paths include
// packing, JNI, and the same native CPU vertex writer.
final class MachinePoseCheck {
    static final int count = 320, size = 64;
    final Matrix4f[] parent = new Matrix4f[count], local = new Matrix4f[count];
    final Matrix3f[] normals = new Matrix3f[count], parts = new Matrix3f[count];
    final Matrix4f model = new Matrix4f();
    final Matrix3f normal = new Matrix3f();
    final Vector3f[] lights = {new Vector3f(1,2,3), new Vector3f(-1,1,2)};
    final int[] swaps = {4,8};
    final CreateMeshState state = new CreateMeshState();
    final int[] jobs = new int[count*8], vertices = new int[count*size*9];
    final float[] packed = new float[count*64];

    MachinePoseCheck() {
        for (int i=0; i<count; i++) {
            parent[i] = new Matrix4f().translate(i%7,3,-i%9);
            if ((i&3)==0) parent[i].rotateY(.14f*i);
            local[i] = new Matrix4f().translate(-.5f,.25f,.5f).rotateX(.07f*i);
            normals[i] = new Matrix3f(parent[i]);
            parts[i] = new Matrix3f(local[i]);
            jobs[i*8+1] = i*size*36;
            jobs[i*8+2] = size;
            jobs[i*8+4] = i*size*9;
        }
        for (int k=0; k<vertices.length; k+=9) {
            vertices[k]=Float.floatToRawIntBits(.72f);
            vertices[k+1]=Float.floatToRawIntBits(.3125f);
            vertices[k+2]=Float.floatToRawIntBits(-.23f);
            vertices[k+3]=-1;
            vertices[k+8]=0x7f00;
        }
    }

    long time(boolean nativePose, ByteBuffer out) {
        long start = System.nanoTime();
        int base = 0;
        for (int i=0; i<count; ++i) {
            Matrix4f a = parent[i];
            Matrix3f b = normals[i];
            int mode = 0;
            if (nativePose) {
                mode = CreateMeshState.mode(a,local[i]);
                if (mode == 0) throw new AssertionError("missing native pose");
            } else {
                a = model.set(a).mul(local[i]);
                b = normal.set(b).mul(parts[i]);
            }
            jobs[i*8+3] = base;
            jobs[i*8+7] = 36 | (mode << 7);
            System.arraycopy(state.prepare(a,b,lights,1,1,1,1,false,swaps),0,packed,base,39);
            base += 39;
            if (nativePose) {
                local[i].get(packed,base);
                parts[i].get(packed,base+16);
                base += 25;
            }
        }
        if (!MeshBatch.geometry(jobs,count,packed,base,vertices,vertices.length,out))
            throw new AssertionError("pose replay failed");
        return System.nanoTime()-start;
    }

    void run() {
        var a = ByteBuffer.allocateDirect(count*size*36);
        var b = ByteBuffer.allocateDirect(a.capacity());
        long[] java = new long[21], arm = new long[21];
        for (int i=-2; i<java.length; ++i) {
            long x = time((i&1)!=0,(i&1)==0?a:b);
            long y = time((i&1)==0,(i&1)==0?b:a);
            if (a.mismatch(b)!=-1) throw new AssertionError("vertex mismatch");
            if (i>=0) {
                java[i] = (i&1)==0 ? x : y;
                arm[i] = (i&1)==0 ? y : x;
            }
        }
        Arrays.sort(java);
        Arrays.sort(arm);
        System.out.println("PASS Zero "+count+" poses, median JOML "+java[10]/1000+" us, native "+arm[10]/1000+" us");
    }
}
