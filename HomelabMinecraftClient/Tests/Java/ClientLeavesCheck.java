package cpw.mods.modlauncher;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Verify both dispatch rules and the completed ModLauncher hook. Use the
// implementation from the built client for the synthetic tree tests.
public final class ClientLeavesCheck implements Opcodes {
    private static final String OWNER="net/minecraft/world/entity/Entity";

    private static MethodNode method(ClassNode node, int access, String name, String desc) {
        var method = new MethodNode(access,name,desc,null,null);
        node.methods.add(method);
        return method;
    }

    public static void main(String[] args) throws Exception {
        var node=new ClassNode();
        node.name=OWNER;
        var caller=method(node,ACC_PUBLIC,"run","()V");
        int i=0;
        for (int flags : new int[]{ACC_PRIVATE,ACC_FINAL,ACC_PUBLIC,ACC_STATIC,ACC_PRIVATE|ACC_SYNCHRONIZED}) {
            boolean stat=(flags&ACC_STATIC)!=0;
            var getter=method(node,flags,"read"+i++,"()I");
            if (!stat) getter.visitVarInsn(ALOAD,0);
            getter.visitFieldInsn(stat?GETSTATIC:GETFIELD,OWNER,"field","I");
            getter.visitInsn(IRETURN);
            if (!stat) caller.visitVarInsn(ALOAD,0);
            caller.visitMethodInsn(stat?INVOKESTATIC:INVOKEVIRTUAL,OWNER,getter.name,getter.desc,false);
            caller.visitInsn(POP);
        }
        var altered=method(node,ACC_FINAL,"altered","()I");
        altered.visitVarInsn(ALOAD,0);
        altered.visitFieldInsn(GETFIELD,OWNER,"field","I");
        altered.visitInsn(ICONST_1);
        altered.visitInsn(IADD);
        altered.visitInsn(IRETURN);
        caller.visitVarInsn(ALOAD,0);
        caller.visitMethodInsn(INVOKEVIRTUAL,OWNER,altered.name,altered.desc,false);
        caller.visitInsn(POP);
        caller.visitInsn(RETURN);
        ClientLeaves.prepare(node,"computing_frames");
        if (ClientLeaves.specialize(node)!=3 || ClientLeaves.specialize(node)!=0)
            throw new AssertionError("virtual, synchronized or modified getter");
        var launcher=new ClassNode();
        new ClassReader("cpw/mods/modlauncher/ClassTransformer").accept(launcher,0);
        int count=0;
        for (var m : launcher.methods) for (var insn : m.instructions)
            if (insn instanceof MethodInsnNode c && c.owner.endsWith("/ClientLeaves")
                    && c.name.equals("prepare") && c.getNext().getNext() instanceof MethodInsnNode next
                    && next.name.equals("accept")) count++;
        if (count!=1) throw new AssertionError("writer hook");
        System.out.println("PASS final tree writer, field dispatch, frame computation and modified methods");
    }
}
