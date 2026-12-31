import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Random;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Quaternionf;

final class NativePoseCheck {
    private static final int COLOR = 0xff884422, LIGHT = 0xf000f0, OVERLAY = 0xa0000;
    private static final int GUARD = 0x13572468;
    private static final int[] JOB = {3, 4, 4, 0, 0, LIGHT, OVERLAY, COLOR};
    private static final ByteBuffer OUT = ByteBuffer.allocateDirect(152).order(ByteOrder.nativeOrder());
    private static final int[] DATA = new int[36];
    private static final int[] NORMALS = {127, 129 << 8, 127 << 16, 0x56484a};
    private static int cases;

    private static int component(int packed, int axis) {
        return (byte)(packed >>> (axis * 8));
    }

    private static void check(Matrix4f parent, Matrix3f normals, boolean trusted,
                              float tx, float ty, float tz, float x, float y, float z) {
        int trial = ++cases;
        float[] state = new float[36];
        parent.get(state);
        normals.get(state, 16);
        state[25] = .25f; state[26] = .125f; state[27] = .5f; state[28] = .25f;
        state[29] = trusted ? 3 : 2;
        state[30] = tx; state[31] = ty; state[32] = tz;
        state[33] = x; state[34] = y; state[35] = z;
        float[] original = state.clone();
        OUT.putInt(0, GUARD).putInt(148, GUARD);
        if (!MeshBatch.geometry(JOB, 1, state, state.length, DATA, DATA.length, OUT)
                || OUT.getInt(0) != GUARD || OUT.getInt(148) != GUARD || !Arrays.equals(state, original))
            throw new AssertionError("Guard, input copy or dispatch failure at trial " + trial);

        Matrix4f pose = new Matrix4f(parent).translate(tx, ty, tz).rotateZYX(z, y, x);
        Matrix3f normal = new Matrix3f(normals).rotateZYX(z, y, x);
        for (int i = 0; i < 4; i++) {
            int v = 9*i, dst = 4 + 36*i;
            Vector3f pos = pose.transformPosition(new Vector3f(Float.intBitsToFloat(DATA[v]),
                Float.intBitsToFloat(DATA[v+1]), Float.intBitsToFloat(DATA[v+2])));
            Vector3f n = normal.transform(new Vector3f(component(NORMALS[i],0)/127f,
                component(NORMALS[i],1)/127f, component(NORMALS[i],2)/127f));
            if (!trusted) n.normalize();
            for (int axis = 0; axis < 3; axis++) {
                float actual = OUT.getFloat(dst + 4*axis);
                if (!(Math.abs(actual - pos.get(axis)) <= 1e-5f))
                    throw new AssertionError("Position trial=" + trial + " axis=" + axis
                        + " got=" + actual + " expected=" + pos.get(axis) + " angles=" + x + "," + y + "," + z);
                int packed = component(OUT.getInt(dst+32), axis);
                int expected = (int)(127f * Math.max(-1f, Math.min(1f, n.get(axis))));
                if (Math.abs(packed - expected) > 1)
                    throw new AssertionError("Normal trial=" + trial + " axis=" + axis
                        + " got=" + packed + " expected=" + expected);
            }
            if (OUT.getInt(dst+12) != COLOR || OUT.getFloat(dst+16) != .5f
                    || OUT.getFloat(dst+20) != .1875f || OUT.getInt(dst+24) != OVERLAY
                    || OUT.getInt(dst+28) != LIGHT)
                throw new AssertionError("Lost cube attributes at trial " + trial);
        }
    }

    private static void spindle() {
        Random random = new Random(32);
        int[] job = {0, 4, 4, 0, 0, LIGHT, OVERLAY, 36};
        for (int i=0; i<4096; ++i) {
            int axis = i % 3;
            job[7] = 36 | ((5+axis) << 7);
            float angle = i < 3 ? 0 : random.nextFloat(-6.283f, 6.283f);
            float[] state = new float[38];
            Matrix4f pose = new Matrix4f().translation(5,-1,.5f).rotateY(random.nextFloat());
            Matrix3f normal = new Matrix3f().rotateX(random.nextFloat());
            pose.get(state); normal.get(state,16);
            Arrays.fill(state,31,36,1f);
            state[37] = angle;
            OUT.putInt(0,GUARD).putInt(148,GUARD);
            if (MeshBatch.geometry(job,1,state,37,DATA,36,OUT)
                || !MeshBatch.geometry(job,1,state,38,DATA,36,OUT)
                || OUT.getInt(0)!=GUARD || OUT.getInt(148)!=GUARD) throw new AssertionError("Spindle bounds");
            Quaternionf q = new Quaternionf().setAngleAxis(angle,axis==0?1:0,axis==1?1:0,axis==2?1:0);
            pose.translate(.5f,.5f,.5f).rotate(q).translate(-.5f,-.5f,-.5f);
            normal.rotate(q);
            for (int v=0; v<4; ++v) {
                int b = 4 + 36*v;
                Vector3f pos = pose.transformPosition(new Vector3f(Float.intBitsToFloat(DATA[v*9]),
                    Float.intBitsToFloat(DATA[v*9+1]),Float.intBitsToFloat(DATA[v*9+2])));
                Vector3f n = normal.transform(new Vector3f(component(NORMALS[v],0)/127f,
                    component(NORMALS[v],1)/127f,component(NORMALS[v],2)/127f));
                for (int k=0; k<3; ++k)
                    if (!(Math.abs(OUT.getFloat(b+4*k)-pos.get(k)) <= 1e-5f)
                        || Math.abs(component(OUT.getInt(b+32),k) - (int)(127f*Math.max(-1f,Math.min(1f,n.get(k)))))>1)
                        throw new AssertionError("Spindle rotation " + i + " axis " + axis);
            }
        }
        System.out.println("PASS JNI centered spindle rotations against JOML, 4096 trials");
    }

    private static void machineRuns() {
        Random rnd = new Random(51);
        int token = MeshBatch.retainTemplate(DATA);
        if (token >= 0 || MeshBatch.retainTemplate(new int[35]) != 0)
            throw new AssertionError("Invalid template registration");
        for (int stride : new int[]{32,36}) for (int n=2; n<=64; n++) {
            int[] jobs = new int[8*n];
            int flags = stride | (9+n%3)<<7;
            float[] states = new float[41*n];
            int bytes = 4*n*stride;
            var expected = ByteBuffer.allocateDirect(bytes);
            var actual = ByteBuffer.allocateDirect(bytes);
            for (int k=0; k<n; k++) {
                int s=41*k;
                int[] job = {0,4*stride*k,4,s,0,LIGHT-16*(k%16),-1,flags};
                System.arraycopy(job,0,jobs,8*k,8);
                new Matrix4f().translation(k,n,2).rotateY(.71f).get(states,s);
                new Matrix3f().rotateY(.71f).get(states,s+16);
                Arrays.fill(states,s+31,s+37,1f);
                states[s+37]=2;
                states[s+38]=rnd.nextFloat(0,65536);
                states[s+39]=rnd.nextFloat(-256,256);
                states[s+40]=rnd.nextFloat(-180,180);
            }
            if (!MeshBatch.geometry(jobs,n,states,states.length,DATA,36,expected))
                throw new AssertionError("Reference machine draws rejected");
            for (int k=1; k<n; k++) {
                Arrays.fill(jobs,k*8,k*8+8,-777);
                jobs[k*8+5]=LIGHT-16*(k%16);
            }
            jobs[7] |= (n-1)<<16;
            jobs[4] = token;
            if (!MeshBatch.geometry(jobs,n,states,states.length,DATA,0,actual)
                    || expected.mismatch(actual)!=-1) throw new AssertionError("Resident machine run " + n);
            jobs[4] = -1;
            if (MeshBatch.geometry(jobs,n,states,states.length,DATA,0,actual))
                throw new AssertionError("Resident range outside arena");
            jobs[4] = 0;
            if (!MeshBatch.geometry(jobs,n,states,states.length,DATA,36,actual)
                    || expected.mismatch(actual)!=-1) throw new AssertionError("Run mismatch " + n);
            actual.putInt(0,GUARD);
            if (MeshBatch.geometry(jobs,n-1,states,states.length,DATA,36,actual)
                    || MeshBatch.geometry(jobs,n,states,states.length-1,DATA,36,actual)
                    || MeshBatch.geometry(jobs,n,states,states.length,DATA,36,actual.slice(0,bytes-4)))
                throw new AssertionError("Accepted a truncated instance run");
            states[states.length-5]=0;
            if (MeshBatch.geometry(jobs,n,states,states.length,DATA,36,actual) || actual.getInt(0)!=GUARD)
                throw new AssertionError("Inconsistent shade count or partial output");
        }
        System.out.println("PASS 126 Create runs in both formats, independent light, phase and malformed spans");
    }

    // One copied template, three independent instances with different
    // transforms. Compare to separate draws using Create's original angle.
    private static void instances() {
        Random random = new Random(34);
        int[] jobs = new int[24];
        float[] states = new float[120];
        ByteBuffer actual = ByteBuffer.allocateDirect(432);
        ByteBuffer expected = ByteBuffer.allocateDirect(144);
        for (int i=0; i<1024; ++i) {
            for (int axis=0; axis<3; ++axis) {
                int start = 40*axis;
                int[] job = {0,144*axis,4,start,0, LIGHT-axis*16,OVERLAY,36 | ((9+axis)<<7)};
                System.arraycopy(job,0,jobs,axis*8,8);
                new Matrix4f().translation(2,axis,0).rotateY(.27f).get(states,start);
                new Matrix3f().rotateY(.27f).get(states,start+16);
                Arrays.fill(states,start+31,start+36,1f);
                states[start+37] = random.nextFloat(0, 1048576f);
                states[start+38] = i==0 ? 0 : random.nextFloat(-256,256);
                states[start+39] = random.nextFloat(-180,180);
            }
            if (!MeshBatch.geometry(jobs,3,states,120,DATA,36,actual))
                throw new AssertionError("Shared template rejected");
            for (int axis=0; axis<3; ++axis) {
                float[] state = Arrays.copyOfRange(states,40*axis,40*axis+40);
                state[37] = (state[37]*state[38]*3f/10f+state[39])%360f/180f*(float)Math.PI;
                int[] job = {0,0,4,0,0,LIGHT-axis*16,OVERLAY,36 | ((5+axis)<<7)};
                if (!MeshBatch.geometry(job,1,state,38,DATA,36,expected)
                    || expected.mismatch(actual.slice(axis*144,144)) != -1)
                    throw new AssertionError("Spindle instance " + i + "/" + axis);
            }
        }
        actual.putInt(0,GUARD);
        if (MeshBatch.geometry(jobs,3,states,119,DATA,36,actual)) throw new AssertionError("Truncated phase");
        states[118] = Float.NaN;
        if (MeshBatch.geometry(jobs,3,states,120,DATA,36,actual) || actual.getInt(0)!=GUARD)
            throw new AssertionError("Invalid speed or partial output");
        System.out.println("PASS 3072 shared spindle instances vs independent draws, malformed phase rejected");
    }

    private static void groups() {
        Random r = new Random(38);
        for (int n=2; n<=16; n++) {
            int[] jobs = new int[n*8], vertices = new int[n*216];
            float[] states = new float[n*36];
            ByteBuffer expected = ByteBuffer.allocateDirect(8+n*864), actual = ByteBuffer.allocateDirect(8+n*864);
            for (int round=0; round<32; round++) {
                new Matrix4f().translation(0,round,3).rotateZ(.8f).scale(.5f).get(states);
                new Matrix3f().rotateX(.39f).get(states,16);
                states[27] = states[28] = 1;
                states[29] = 2+(round&1);
                for (int i=0; i<n; i++) {
                    int[] job = {3,4+864*i,24,36*i,216*i,LIGHT,OVERLAY,COLOR};
                    System.arraycopy(job,0,jobs,i*8,8);
                    System.arraycopy(states,0,states,i*36,30);
                    for (int j=30; j<36; j++) states[36*i+j] = r.nextFloat(-3,3);
                    for (int k=0;k<6;k++) System.arraycopy(DATA,0,vertices,216*i+36*k,36);
                    vertices[216*i] = Float.floatToRawIntBits(i+.125f);
                }
                if (!MeshBatch.geometry(jobs,n,states,states.length,vertices,vertices.length,expected))
                    throw new AssertionError("Independent parts");
                jobs[2] = 24*n;
                states[29] += 2;
                Arrays.fill(jobs,8,jobs.length,-1);
                for (int i=1;i<n;i++) Arrays.fill(states,36*i,36*i+30,Float.NaN);
                if (!MeshBatch.geometry(jobs,n,states,states.length,vertices,vertices.length,actual)
                        || !expected.equals(actual)) throw new AssertionError("Sibling pose or winding");
                actual.putInt(4,GUARD);
                if (MeshBatch.geometry(jobs,n-1,states,states.length,vertices,vertices.length,actual)
                        || MeshBatch.geometry(jobs,n,states,states.length-1,vertices,vertices.length,actual)
                        || MeshBatch.geometry(jobs,n,states,states.length,vertices,vertices.length-1,actual)
                        || actual.getInt(4)!=GUARD) throw new AssertionError("Truncated group");
            }
        }
        System.out.println("PASS 480 animal groups vs independent native poses and truncated ranges");
    }

    private static void compound() {
        Random r = new Random(48);
        for (int n=2; n<=16; ++n) {
            int[] jobs = new int[n*8];
            float[] states = new float[36*n];
            int[] vertices = new int[216*n*8];
            ByteBuffer actual = ByteBuffer.allocateDirect(8+vertices.length*4);
            ByteBuffer expected = ByteBuffer.allocateDirect(actual.capacity());
            for (int trial=0; trial<32; ++trial) {
                new Matrix4f().translation(1,-3,trial).rotateY(.4f).scale(.75f).get(states);
                new Matrix3f().rotateY(.4f).get(states,16);
                states[25] = states[26] = 0;
                states[27] = states[28] = 1;
                states[29] = 2+(trial&1);
                int words = 0;
                for (int i=0;i<n;++i) {
                    int cubes = i==0 ? 3 : 1+r.nextInt(8);
                    int[] job = {3,4+words*4,cubes*24,36*i,words,LIGHT,OVERLAY,COLOR};
                    System.arraycopy(job,0,jobs,8*i,8);
                    System.arraycopy(states,0,states,36*i,30);
                    for (int j=30;j<36;++j) states[36*i+j] = r.nextFloat(-3,3);
                    for (int j=0;j<cubes*6;++j) {
                        System.arraycopy(DATA,0,vertices,words,36);
                        vertices[words] = Float.floatToIntBits(r.nextFloat());
                        words += 36;
                    }
                }
                actual.clear().limit(8+4*words);
                expected.clear().limit(actual.limit());
                actual.putInt(4,GUARD);
                if (!MeshBatch.geometry(jobs,n,states,states.length,vertices,words,expected))
                    throw new AssertionError("Separate bones");
                for (int i=0;i<n;i++) states[36*i+25] = jobs[8*i+2]/24;
                states[26] = n;
                states[29] += 4;
                jobs[2] = words/9;
                Arrays.fill(jobs,8,jobs.length,-1);
                if (!MeshBatch.geometry(jobs,n,states,states.length,vertices,words,actual)
                        || !actual.equals(expected)) throw new AssertionError("Compound pose mismatch");
                actual.putInt(4,GUARD);
                for (float invalid : new float[]{Float.NaN,Float.POSITIVE_INFINITY,0,1.5f,2,9}) {
                    states[25] = invalid;
                    if (MeshBatch.geometry(jobs,n,states,states.length,vertices,words,actual)
                            || actual.getInt(4)!=GUARD) throw new AssertionError("Invalid cube span");
                }
                states[25] = 3;
                if (MeshBatch.geometry(jobs,n-1,states,states.length,vertices,words,actual)
                        || MeshBatch.geometry(jobs,n,states,states.length-1,vertices,words,actual)
                        || MeshBatch.geometry(jobs,n,states,states.length,vertices,words-1,actual)
                        || actual.getInt(4)!=GUARD) throw new AssertionError("Truncated rig");
            }
        }
        System.out.println("PASS 480 compound animal rigs vs separate draws and invalid span rejection");
    }

    // Different tints, lights and moving limbs may read the same bytes.
    // Compare shared geometry with independent copies including every output byte.
    private static void sharedAnimals() {
        for (int bones : new int[]{6,8}) for (int extras : new int[]{0,1,3}) {
            int draws = 24, count = bones*draws, words = (bones+extras)*216;
            int[] jobs = new int[count*8], vertices = new int[words*draws];
            float[] poses = new float[36*count];
            for (int i=0; i<words; i+=36) System.arraycopy(DATA,0,vertices,i,36);
            for (int i=0; i<draws; i++) {
                int j=i*bones*8, s=i*bones*36;
                int[] job={3,4*i*words,words/9,s,i*words,LIGHT-i*16,OVERLAY+i,COLOR-i};
                System.arraycopy(job,0,jobs,j,8);
                System.arraycopy(vertices,0,vertices,i*words,words);
                new Matrix4f().translation(i,2,-3).get(poses,s);
                new Matrix3f().get(poses,s+16);
                poses[s+26]=extras==0 ? 0 : bones;
                poses[s+27]=poses[s+28]=1;
                poses[s+29]=(extras==0 ? 4 : 6)+(i&1);
                for (int k=0; k<bones; k++) {
                    if (extras!=0) poses[s+36*k+25]=k==0 ? 1+extras : 1;
                    poses[s+36*k+33]=(k+i)*.12f;
                }
            }
            var expected=ByteBuffer.allocateDirect(vertices.length*4);
            var actual=ByteBuffer.allocateDirect(expected.capacity());
            if (!MeshBatch.geometry(jobs,count,poses,poses.length,vertices,vertices.length,expected))
                throw new AssertionError("Unshared animals");
            for (int i=0; i<draws; i++) jobs[8*i*bones+4]=0;
            if (!MeshBatch.geometry(jobs,count,poses,poses.length,vertices,words,actual)
                    || !expected.equals(actual)) throw new AssertionError("Shared animals");
            int token = MeshBatch.retainTemplate(Arrays.copyOf(vertices,words));
            if (token >= 0) throw new AssertionError("Missing resident animal template");
            for (int i=0; i<draws; i++) jobs[8*i*bones+4]=token;
            actual.putInt(0,GUARD);
            if (!MeshBatch.geometry(jobs,count,poses,poses.length,vertices,0,actual)
                    || !expected.equals(actual)) throw new AssertionError("Resident animals");
            for (int i=0; i<draws; i++) jobs[8*i*bones+4]=0;
            actual.putInt(0,GUARD);
            if (MeshBatch.geometry(jobs,count,poses,poses.length,vertices,words-1,actual)
                    || actual.getInt(0)!=GUARD) throw new AssertionError("Truncated animal template");
        }
        System.out.println("PASS 144 shared animal draws vs separate meshes with live pose, light and color");
    }

    public static void main(String[] args) {
        System.load(args[0]);
        for (int i = 0; i < 4; i++) {
            int v = i*9;
            DATA[v] = Float.floatToIntBits(i == 0 ? -.75f : .5f);
            DATA[v+1] = Float.floatToIntBits(i == 1 ? .25f : -.5f);
            DATA[v+2] = Float.floatToIntBits(i == 2 ? .375f : 0f);
            DATA[v+4] = Float.floatToIntBits(.5f);
            DATA[v+5] = Float.floatToIntBits(.25f);
            DATA[v+8] = NORMALS[i];
        }
        spindle();
        instances();
        machineRuns();
        groups();
        compound();
        sharedAnimals();
        int[] large = new int[65536*9];
        if (MeshBatch.retainTemplate(large) >= 0 || MeshBatch.retainTemplate(large) != 0)
            throw new AssertionError("Resident capacity fallback");
        System.out.println("PASS resident machine and animal geometry, bad offsets and arena exhaustion");
        float half = (float)(Math.PI/2);
        float[] edges = {0, -0f, .00001f, half, half-.0001f, half+.0001f, -half, 2*half, -2*half, 4*half};
        for (boolean trusted : new boolean[]{false, true}) {
            Matrix4f id = new Matrix4f();
            Matrix3f n = new Matrix3f();
            check(id, n, trusted, 0,0,0, 0,0,0);
            for (float a : edges) {
                check(id, n, trusted, 1,-2,.25f, a,0,0);
                check(id, n, trusted, 0,0,0, 0,a,0);
                check(id, n, trusted, 0,0,0, 0,0,a);
                check(id, n, trusted, 0,0,0, a,-a,a);
            }
            float[] truncated = new float[36];
            truncated[29] = trusted ? 3 : 2;
            for (int length = 29; length < 36; length++) {
                for (int i = 0; i < OUT.capacity(); i += 4) OUT.putInt(i, GUARD);
                if (MeshBatch.geometry(JOB, 1, truncated, length, DATA, DATA.length, OUT))
                    throw new AssertionError("Accepted truncated state of length " + length);
                for (int i = 0; i < OUT.capacity(); i += 4)
                    if (OUT.getInt(i) != GUARD) throw new AssertionError("Rejected draw wrote output");
            }
        }
        Random r = new Random(31);
        for (int i = 0; i < 4096; i++) {
            boolean trusted = (i & 1) != 0;
            Matrix4f pose = new Matrix4f().translation(r.nextFloat(-8,8), r.nextFloat(-8,8), r.nextFloat(-8,8))
                .rotateZYX(r.nextFloat(), r.nextFloat(), r.nextFloat()).scale(-1f, .25f, 1.5f);
            Matrix3f normal = new Matrix3f().rotationZYX(r.nextFloat(), r.nextFloat(), r.nextFloat());
            if (!trusted) normal.scale(.3f, -1.5f, 2.25f);
            check(pose, normal, trusted, r.nextFloat(), -r.nextFloat(), r.nextFloat(),
                r.nextFloat(-6,6), r.nextFloat(-6,6), r.nextFloat(-6,6));
        }
        System.out.println("PASS JNI cube poses vs JOML, " + cases + " trials and truncated records");
    }
}
