import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.FluidTiles;
import com.nowcent.homelab.minecraftclient.performance.PipeRange;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.createmod.catnip.render.FluidRenderHelper;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public final class FluidCheck implements VertexConsumer {
    private static final int FACES = 128;
    final PoseStack pose = new PoseStack();
    final FluidTiles cache = new FluidTiles();
    final ByteBuffer expected = buffer(), actual = buffer();
    final int[] jobs = new int[8*FACES], data = new int[80*FACES];
    final float[] matrices = new float[16*FACES];
    TextureAtlasSprite sprite = new TextureAtlasSprite(.11f,.59f);
    int offset, words, count, vertices;

    static ByteBuffer buffer() { return ByteBuffer.allocateDirect(32*16*FACES).order(ByteOrder.nativeOrder()); }
    static void check(boolean ok) { if (!ok) throw new AssertionError("fluid mismatch"); }
    public VertexConsumer addVertex(float x,float y,float z) {
        offset += 32;
        expected.putFloat(offset,x).putFloat(offset+4,y).putFloat(offset+8,z);
        return this;
    }
    public VertexConsumer setUv(float u,float v) { expected.putFloat(offset+16,u).putFloat(offset+20,v); return this; }
    public VertexConsumer setUv1(int u,int v) { throw new AssertionError(); }
    public VertexConsumer setUv2(int u,int v) { expected.putInt(offset+24,u|(v<<16)); return this; }
    public VertexConsumer setColor(int r,int g,int b,int a) {
        expected.putInt(offset+12, r|(g<<8)|(b<<16)|(a<<24)); return this;
    }
    static int pack(float v) { return (int)(Math.clamp(v,-1f,1f)*127)&255; }
    public VertexConsumer setNormal(float x,float y,float z) {
        expected.putInt(offset+28,pack(x)|(pack(y)<<8)|(pack(z)<<16)); return this;
    }
    void draw(boolean batch, Direction face, float b, float d, float scale, int n) {
        count = vertices = words = 0;
        if (!batch) offset = -32;
        for (int i=0; i<n; ++i) {
            int light=0xf00020+i, color=0x80ea3571+i;
            if (!batch) {
                FluidRenderHelper.renderTiledFace(face,-.1875f,b,.1875f,d,.17f,this,pose,light,color,sprite,scale);
                continue;
            }
            int[] tile = cache.local(face,-.1875f,b,.1875f,d,.17f,sprite,scale);
            int j = count*8;
            jobs[j]=4; jobs[j+1]=vertices*32; jobs[j+2]=tile.length/5;
            jobs[j+3]=count*16; jobs[j+4]=words; jobs[j+5]=light;
            jobs[j+6]=(color&0xff00ff00)|((color&255)<<16)|((color>>16)&255);
            jobs[j+7]=cache.packedNormal(pose.last(),face);
            pose.last().pose().get(matrices,count*16);
            System.arraycopy(tile,0,data,words,tile.length);
            words+=tile.length;
            vertices+=tile.length/5;
            count++;
        }
        if (batch) check(MeshBatch.geometry(jobs,count,matrices,count*16,data,words,actual));
    }
    void verify() {
        check(offset+32==vertices*32);
        for (int i=0; i<vertices*32; i+=4) {
            if (expected.getInt(i)==actual.getInt(i)) continue;
            if (i%32<12 && Math.abs(expected.getFloat(i)-actual.getFloat(i))<.000002f) continue;
            throw new AssertionError("byte "+i+" expected "+Integer.toHexString(expected.getInt(i))
                +" got "+Integer.toHexString(actual.getInt(i)));
        }
    }
    void run() {
        pose.translate(1.25,3.125,-2.5);
        pose.mulPose(new Quaternionf().rotationXYZ(.5f,.75f,-1f));
        pose.scale(1f,1.25f,.875f);
        int total=0;
        for (var face:Direction.values()) for (float scale:new float[]{.5f,1f}) {
            for (float b:new float[]{-.1375f,0f,.5f}) {
                sprite=new TextureAtlasSprite(b+.375f,.793f);
                draw(false,face,b,1f,scale,2);
                draw(true,face,b,1f,scale,2);
                verify();
                total+=vertices;
                check(!MeshBatch.geometry(jobs,count,matrices,count*16,data,words-1,actual));
                check(!MeshBatch.geometry(jobs,count,matrices,count*16-1,data,words,actual));
            }
        }
        check(cache.local(Direction.UP,0,0,2,1,0,sprite,1)==null);
        check(cache.local(Direction.UP,0,0,1,1,Float.NaN,sprite,1)==null);
        System.out.println("PASS "+total+" Catnip fluid vertices across six faces, live lighting and tint, range guards");
        long[] a=new long[15], b=new long[15];
        for (int i=0; i<a.length; i++) {
            long t=System.nanoTime();
            draw(false,Direction.SOUTH,0,.5f,.5f,FACES);
            long u=System.nanoTime();
            draw(true,Direction.SOUTH,0,.5f,.5f,FACES);
            long v=System.nanoTime();
            verify();
            a[i]=u-t; b[i]=v-u;
        }
        Arrays.sort(a); Arrays.sort(b);
        System.out.println("PASS Zero fluid "+vertices+" vertices, median Catnip "+a[7]/1000+" us, cached native CPU "+b[7]/1000+" us");
    }
    public static void main(String[] args) {
        check(System.getProperty("java.vm.name").contains("Zero"));
        PipeRange range=new PipeRange();
        BlockPos p=new BlockPos(1,2,3);
        Vec3 eye=new Vec3(1,3,4);
        for (int i=0; i<100; i++) {
            range.begin();
            check(range.active() && !range.matches(p,eye,42));
            range.remember(p,eye,42,i%2==0);
            check(range.matches(p,eye,42) && range.value()==(i%2==0));
            check(!range.matches(p,eye,43) && !range.matches(p,new Vec3(1,3,4),42));
            check(!range.matches(new BlockPos(1,2,3),eye,42));
            range.end();
            check(!range.active() && !range.matches(p,eye,42));
        }
        System.out.println("PASS pipe range scope, camera changes and per-tick reset");
        new FluidCheck().run();
        new MachinePoseCheck().run();
        MatrixCopyCheck.main(new String[0]);
        new PaletteReadCheck().run();
    }
}
