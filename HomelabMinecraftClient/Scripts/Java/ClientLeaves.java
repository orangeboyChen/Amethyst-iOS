package cpw.mods.modlauncher;

import java.util.HashMap;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

// Operate on the final tree, after the launch plugins have returned. Never
// reuse class bytes, bypass a transformer, or depend on class load order.
final class ClientLeaves implements Opcodes {
    private static final boolean enabled = !Boolean.getBoolean("homelab.disableClientLeaves");
    static void prepare(ClassNode owner, String reason) {
        if (!enabled || !"classloading".equals(reason)) return;
        switch (owner.name) {
            case "net/minecraft/world/entity/Entity", "net/minecraft/world/level/Level",
                 "net/minecraft/client/Minecraft", "net/minecraft/client/renderer/RenderType" -> specialize(owner);
        }
    }

    private static AbstractInsnNode op(AbstractInsnNode n) {
        while (n!=null && n.getOpcode()<0) n=n.getNext();
        return n;
    }

    // Same declaring class and same stack effect. Reject all overrides,
    // synchronized bodies, conversions, hooks and methods with handlers.
    private static FieldInsnNode getter(ClassNode owner, MethodNode m) {
        if (!m.desc.startsWith("()") || (m.access & (ACC_SYNCHRONIZED|ACC_NATIVE|ACC_ABSTRACT))!=0
                || (m.access & (ACC_PRIVATE|ACC_FINAL|ACC_STATIC))==0 && (owner.access & ACC_FINAL)==0
                || !m.tryCatchBlocks.isEmpty()) return null;
        boolean stat=(m.access & ACC_STATIC)!=0;
        AbstractInsnNode n=op(m.instructions.getFirst());
        if (!stat) {
            if (!(n instanceof VarInsnNode v && v.getOpcode()==ALOAD && v.var==0)) return null;
            n=op(n.getNext());
        }
        if (!(n instanceof FieldInsnNode f) || f.getOpcode()!=(stat?GETSTATIC:GETFIELD)
                || !f.owner.equals(owner.name) || !m.desc.substring(2).equals(f.desc)) return null;
        n=op(n.getNext());
        return n!=null && n.getOpcode()==Type.getType(f.desc).getOpcode(IRETURN)
            && op(n.getNext())==null ? f : null;
    }

    static int specialize(ClassNode owner) {
        var getters=new HashMap<String,FieldInsnNode>();
        for (var m : owner.methods) {
            var field=getter(owner,m);
            if (field!=null) getters.put(m.name+m.desc,field);
        }
        if (getters.isEmpty()) return 0;
        int reads=0;
        for (var m : owner.methods) {
            var code=m.instructions;
            for (var i=code.getFirst(); i!=null;) {
                var n=i;
                i=i.getNext();
                if (!(n instanceof MethodInsnNode c) || !c.owner.equals(owner.name)) continue;
                var key=c.name+c.desc;
                var f=getters.get(key);
                if (f!=null && (c.getOpcode()==INVOKESTATIC)==(f.getOpcode()==GETSTATIC)) {
                    code.set(c,new FieldInsnNode(f.getOpcode(),f.owner,f.name,f.desc));
                    reads++;
                }
            }
        }
        if (reads!=0 && Boolean.getBoolean("homelab.traceClientLeaves"))
            System.err.println("[ClientLeaves] "+owner.name+" reads="+reads);
        return reads;
    }
}
