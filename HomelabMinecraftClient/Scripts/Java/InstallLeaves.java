import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// ModLauncher 11.0.5. Use the same tree that its writer will consume.
final class InstallLeaves implements Opcodes {
    public static void main(String[] args) throws Exception {
        String prefix="cpw/mods/modlauncher/";
        try (var fs=FileSystems.newFileSystem(Path.of(args[0]))) {
            Path target=fs.getPath("/"+prefix+"ClassTransformer.class");
            byte[] bytes=Files.readAllBytes(target);
            if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
                    .equals("0a83617583182e740b2f12f0efe2d7b66896842fe20a2011751911d752888507"))
                throw new IllegalStateException("Unexpected ModLauncher class");
            var node=new ClassNode();
            new ClassReader(bytes).accept(node,0);
            int hooks=0;
            for (var m : node.methods) {
                if (!m.name.equals("transform") || !m.desc.equals("([BLjava/lang/String;Ljava/lang/String;)[B")) continue;
                for (var n : m.instructions) {
                    if (!(n instanceof MethodInsnNode call) || !call.owner.equals("org/objectweb/asm/tree/ClassNode")
                            || !call.name.equals("accept") || !(call.getPrevious() instanceof VarInsnNode load)
                            || load.getOpcode()!=ALOAD) continue;
                    var hook=new InsnList();
                    hook.add(new InsnNode(DUP));
                    hook.add(new VarInsnNode(ALOAD,3));
                    hook.add(new MethodInsnNode(INVOKESTATIC,prefix+"ClientLeaves","prepare",
                        "(Lorg/objectweb/asm/tree/ClassNode;Ljava/lang/String;)V",false));
                    m.instructions.insertBefore(load,hook);
                    hooks++;
                }
            }
            if (hooks!=1) throw new IllegalStateException("Unexpected writer count");
            var writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            String helper=prefix+"ClientLeaves.class";
            Files.copy(Path.of(args[1],helper),fs.getPath("/"+helper));
            Files.write(target,writer.toByteArray());
        }
    }
}
