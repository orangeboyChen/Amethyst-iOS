import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nowcent.homelab.minecraftclient.performance.ChainMesh;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Quaternionf;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class ChainMeshCheck implements VertexConsumer {
    final ByteBuffer expected = buffer(), actual = buffer();
    int offset;
    static ByteBuffer buffer() { return ByteBuffer.allocateDirect(32*16).order(ByteOrder.nativeOrder()); }
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    public VertexConsumer addVertex(float x,float y,float z) {
        offset += 32;
        expected.putFloat(offset,x).putFloat(offset+4,y).putFloat(offset+8,z);
        return this;
    }
    public VertexConsumer setUv(float u,float v) { expected.putFloat(offset+16,u).putFloat(offset+20,v); return this; }
    public VertexConsumer setUv1(int u,int v) { return this; } // BLOCK has no overlay
    public VertexConsumer setUv2(int u,int v) { expected.putInt(offset+24,u|(v<<16)); return this; }
    public VertexConsumer setColor(int r,int g,int b,int a) {
        expected.putInt(offset+12, r|(g<<8)|(b<<16)|(a<<24)); return this;
    }
    static int pack(float v) { return (int)(Math.clamp(v,-1f,1f)*127)&255; }
    public VertexConsumer setNormal(float x,float y,float z) {
        expected.putInt(offset+28,pack(x)|(pack(y)<<8)|(pack(z)<<16)); return this;
    }
    public static void main(String[] args) throws Throwable {
        System.load(args[0]);
        new ChainMeshCheck().run();
    }
    void run() throws Throwable {
        String renderer = "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorRenderer";
        String desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;"+"F".repeat(13)+"IIZ";
        var node = new ClassNode();
        new ClassReader("com/nowcent/homelab/minecraftclient/performance/mixin/ChainMeshMixin").accept(node,ClassReader.SKIP_CODE);
        check(node.methods.stream().anyMatch(m -> m.name.equals("homelab$chain") &&
            m.desc.equals(desc+"Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V")));
        // Run the packaged static quad methods in isolation. Initializing
        // the renderer superclass would require a running game registry.
        var source = new ClassNode();
        new ClassReader(renderer).accept(source,ClassReader.SKIP_DEBUG);
        var test = new ClassWriter(0);
        test.visit(source.version,Opcodes.ACC_PUBLIC,"ChainFixture",null,"java/lang/Object",null);
        for (var m : source.methods) {
            if (!java.util.Set.of("renderPart","renderQuad","addVertex").contains(m.name)) continue;
            for (var op : m.instructions) if (op instanceof MethodInsnNode c && c.owner.equals(source.name))
                c.owner = "ChainFixture";
            m.accept(test);
        }
        test.visitEnd();
        var target = MethodHandles.lookup().defineClass(test.toByteArray());
        var original = MethodHandles.privateLookupIn(target,MethodHandles.lookup()).findStatic(target,"renderPart",
            MethodType.fromMethodDescriptorString(desc+")V",target.getClassLoader()));
        var mesh = new ChainMesh();
        int[] jobs = {0,0,16,0,0,-1,-1,32};
        for (int i=0; i<512; i++) {
            var stack = new PoseStack();
            stack.translate(i*.065,1.7,-i*.031);
            stack.mulPose(new Quaternionf().rotationYXZ(i*.042f,i*.007f,.7853982f));
            boolean mip = (i&1)!=0;
            float w = mip ? .0625f : .09375f;
            float length = .125f + (i%63)*.73f;
            float u1 = mip ? .1875f : 0, u2 = mip ? .25f : .1875f;
            float v1 = mip ? 0 : ((i&2)!=0 ? -.5f : i/511f-.5f);
            float v2 = mip ? .0625f : length+v1;
            int start = ((i%16)<<4) | ((i%13)<<20), end = 0xf000f0-start;
            offset = -32;
            original.invokeExact(stack,(VertexConsumer)this,length,0f,w,w,0f,-w,0f,0f,-w,u1,u2,v1,v2,start,end,mip);
            check(offset==15*32);
            mesh.prepare(stack.last(),length,0,w,w,0,-w,0,0,-w,u1,u2,v1,v2,start,end,mip);
            check(MeshBatch.geometry(jobs,1,mesh.state,mesh.state.length,mesh.vertices,mesh.vertices.length,actual));
            for (int b=0; b<actual.capacity(); b+=4) {
                if (actual.getInt(b)==expected.getInt(b)) continue;
                if (b%32<12 && Math.abs(actual.getFloat(b)-expected.getFloat(b))<.00001f) continue;
                throw new AssertionError("case "+i+" byte "+b+" actual "+actual.getInt(b)+" expected "+expected.getInt(b));
            }
        }
        System.out.println("PASS 8192 Create chain vertices, live UVs, mip, endpoint lights, normals and transformed positions");
    }
}
