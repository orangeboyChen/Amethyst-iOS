import java.nio.*;
import java.util.Random;
import org.joml.Vector3f;

public final class LightGridCheck {
    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float gamma(float v) {
        float a=1-v;
        return 1-a*a*a*a;
    }
    private static int expected(float[] p, int x, int y) {
        float b = p[x]*p[17];
        var c = new Vector3f(b, b*((b*.6f+.4f)*.6f+.4f), b*(b*b*.6f+.4f));
        var gray = new Vector3f(.75f);
        c.add(new Vector3f(p[18],p[19],p[20]).mul(p[y]*p[16])).lerp(gray,.04f);
        if (p[21]>0) c.lerp(new Vector3f(c).mul(.7f,.6f,.6f),p[21]);
        float peak = Math.max(c.x, Math.max(c.y,c.z));
        if (p[22]>0 && peak<1) c.lerp(new Vector3f(c).mul(1f/peak),p[22]);
        if (p[23]>0) c.add(-p[23],-p[23],-p[23]);
        c.set(clamp(c.x),clamp(c.y),clamp(c.z));
        c.lerp(new Vector3f(gamma(c.x),gamma(c.y),gamma(c.z)),p[24]).lerp(gray,.04f);
        return 0xff000000 | (int)(clamp(c.z)*255)<<16 | (int)(clamp(c.y)*255)<<8 | (int)(clamp(c.x)*255);
    }
    private static void sections() {
        Random random = new Random(33);
        byte[] sky = new byte[2048], block = new byte[2048];
        int[] packed = new int[4096];
        for (int trial=0; trial<256; trial++) {
            random.nextBytes(sky);
            random.nextBytes(block);
            byte[] s = (trial&1)==0 ? null : sky, b = (trial&2)==0 ? null : block;
            int sd = trial & 15, bd = trial >> 4;
            if (!LightGrid.section(s,sd,b,bd,packed)) throw new AssertionError("Section rejected");
            for (int i=0; i<4096; ++i) {
                int shift = (i%2)*4;
                int sun = s==null ? sd : (s[i/2] >> shift)&15;
                int lamp = b==null ? bd : (b[i/2] >> shift)&15;
                if (packed[i] != ((sun<<20) | (lamp<<4))) throw new AssertionError("Light mismatch at " + i);
            }
        }
        java.util.Arrays.fill(packed,-1);
        if (LightGrid.section(new byte[2047],0,block,0,packed) ||
            LightGrid.section(sky,0,new byte[2049],0,packed) ||
            LightGrid.section(null,16,block,0,packed) ||
            LightGrid.section(sky,0,null,-1,packed) ||
            LightGrid.section(sky,0,block,0,new int[4095]))
            throw new AssertionError("Invalid section accepted");
        for (int item : packed) if (item!=-1) throw new AssertionError("Invalid section wrote output");
        System.out.println("PASS 1048576 packed sky/block values, homogeneous layers and invalid input");
    }

    public static void main(String[] args) {
        System.load(args[0]);
        sections();
        var random = new Random(537);
        var pixels = ByteBuffer.allocateDirect(1024).order(ByteOrder.nativeOrder());
        float[] p = new float[26];
        p[25] = org.joml.Math.fma(1f+0x1p-13f, 1f-0x1p-13f, -1f) != 0 ? 1 : 0;
        for (int i=0; i<4096; ++i) {
            float offset = (i%3==0) ? random.nextFloat()*2-1 : 0;
            for (int n=0; n<16; ++n) {
                float b = n/15f;
                p[n] = b/(4-3*b)+offset;
            }
            p[16] = random.nextFloat();
            p[17] = 1+random.nextFloat();
            p[18] = p[19] = random.nextFloat();
            p[20] = 1;
            for (int k=21; k<=24; ++k) p[k] = (i & 1<<(k-21)) == 0 ? 0 : random.nextFloat();
            if (!LightGrid.fill(p,pixels)) throw new AssertionError(i);
            for (int n=0;n<256;n++) {
                int a = pixels.getInt(4*n), b = expected(p,n%16,n/16);
                if (a!=b) throw new AssertionError(i+" pixel "+n+" "+Integer.toHexString(a)+" / "+Integer.toHexString(b));
            }
        }
        pixels.putInt(0,1234567);
        if (LightGrid.fill(p,ByteBuffer.allocate(1024)) || LightGrid.fill(p,ByteBuffer.allocateDirect(1023))
            || LightGrid.fill(new float[25],pixels)) throw new AssertionError("capacity");
        p[24]=Float.NaN;
        if (LightGrid.fill(p,pixels) || pixels.getInt(0)!=1234567) throw new AssertionError("partial write");
        System.out.println("PASS 1,048,576 light pixels including offset, darkness and vision, FMA="+p[25]);
    }
}
