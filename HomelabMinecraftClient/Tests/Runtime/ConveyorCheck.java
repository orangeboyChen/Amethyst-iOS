import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

// A synthetic isolated replay on the shipped Zero runtime. The reference
// times just the two scrolling coordinates, without any mod callbacks.
// The batch measurement includes packing parameters, copying the template,
// crossing JNI and computing the full vertex, not rendering or world ticks.
final class ConveyorCheck {
    static final int meshes = 64, vertices = 64, stride = 36;
    final int[] jobs = new int[meshes*8], template = new int[vertices*9], data = new int[meshes*vertices*9];
    final float[] states = new float[meshes*43], pose = new float[37];
    final float[] uv = {.423715f,.631287f,.379128f,.217851f,.061764f,-.037129f};
    final ByteBuffer result = ByteBuffer.allocateDirect(meshes*vertices*stride).order(ByteOrder.nativeOrder());
    ConveyorCheck() {
        pose[0]=pose[5]=pose[10]=pose[15]=pose[16]=pose[20]=pose[24]=1;
        pose[26]=pose[31]=pose[32]=pose[33]=pose[34]=1;
        for (int i=0; i<vertices; i++) {
            template[i*9+3] = -1;
            template[i*9+4] = Float.floatToRawIntBits((i+1)/71f);
            template[i*9+5] = Float.floatToRawIntBits((i+2)/89f);
            template[i*9+8] = 0x7f00;
        }
    }
    void reference() {
        for (int i=0; i<meshes; i++) {
            for (int j=0; j<vertices; j++) {
                int base = (i*vertices+j)*stride;
                float u = Float.intBitsToFloat(template[j*9+4]);
                float v = Float.intBitsToFloat(template[j*9+5]);
                result.putFloat(base+16, (u-uv[0])+uv[2]+uv[4]);
                result.putFloat(base+20, (v-uv[1])+uv[3]+uv[5]);
            }
        }
    }
    void batch() {
        for (int i=0; i<meshes; i++) {
            int k=i*8;
            jobs[k]=0; jobs[k+1]=i*vertices*stride; jobs[k+2]=vertices;
            jobs[k+3]=i*43; jobs[k+4]=i*template.length;
            jobs[k+5]=-1; jobs[k+6]=-1; jobs[k+7]=stride|64;
            System.arraycopy(template,0,data,jobs[k+4],template.length);
            System.arraycopy(pose,0,states,i*43,37);
            System.arraycopy(uv,0,states,i*43+37,6);
        }
        if (!MeshBatch.geometry(jobs,meshes,states,states.length,data,data.length,result))
            throw new AssertionError("scroll batch failed");
    }
    void check() {
        if (!System.getProperty("java.vm.name").contains("Zero")) throw new AssertionError("expected Zero");
        reference();
        byte[] expected = new byte[result.capacity()];
        result.get(0,expected);
        for (int i=0; i<meshes*vertices; i++) result.putLong(i*stride+16,0);
        batch();
        var original = ByteBuffer.wrap(expected).order(ByteOrder.nativeOrder());
        for (int i=0; i<meshes*vertices; i++) {
            int offset = i*stride+16;
            if (result.getLong(offset)!=original.getLong(offset)) throw new AssertionError("vertex "+i);
        }
        if (MetalFrame.hidden(new float[32],0,0,0,3)) throw new AssertionError("culling without depth");
        long[] scalar = new long[15], nativeTime = new long[15];
        for (int i=0; i<scalar.length; i++) {
            long a=System.nanoTime();
            reference();
            long b=System.nanoTime();
            batch();
            long c=System.nanoTime();
            scalar[i]=b-a;
            nativeTime[i]=c-b;
        }
        Arrays.sort(scalar);
        Arrays.sort(nativeTime);
        System.out.println("PASS Zero 4096 conveyor vertices, median Java UV only "+scalar[7]/1000+" us, packed native CPU "+nativeTime[7]/1000+" us");
    }
}
