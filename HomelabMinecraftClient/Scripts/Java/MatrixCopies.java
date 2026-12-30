import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.objectweb.asm.*;

// Specialize only unmodified JOML receivers in the private runtime jar.
// Direct field access is cheap for Zero. Custom Matrix*fc implementations
// and subclasses must retain the library's virtual getters and setters.
public final class MatrixCopies implements Opcodes {
    private static void exact(MethodVisitor m, int slot, String owner, Label fallback) {
        m.visitVarInsn(ALOAD, slot);
        m.visitMethodInsn(INVOKEVIRTUAL,"java/lang/Object","getClass","()Ljava/lang/Class;",false);
        m.visitLdcInsn(Type.getObjectType(owner));
        m.visitJumpInsn(IF_ACMPNE, fallback);
    }

    private static void patch(Path file, int n, String expected) throws Exception {
        byte[] data = Files.readAllBytes(file);
        if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).equals(expected))
            throw new IllegalStateException("Unexpected JOML matrix " + file);
        ClassReader r = new ClassReader(data);
        // Only add a prefix and one empty-stack branch. Keep original frames.
        ClassWriter w = new ClassWriter(r, ClassWriter.COMPUTE_MAXS);
        String owner = r.getClassName();
        int[] changes = {0};
        r.accept(new ClassVisitor(ASM9, w) {
            @Override public void visit(int version, int access, String name, String signature,
                                        String parent, String[] interfaces) {
                // The stock matrices target class version 46. Loading a Class
                // literal with ldc requires at least class version 49.
                super.visit(Math.max(version,V1_5), access, name, signature, parent, interfaces);
            }
            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] errors) {
                var m = super.visitMethod(access, name, desc, sig, errors);
                boolean set = name.equals("set") && desc.equals("(L"+owner+"c;)L"+owner+";");
                boolean get = name.equals("get") && (desc.equals("([FI)[F") || desc.equals("([F)[F"));
                if (!set && !get) return m;
                changes[0]++;
                return new MethodVisitor(ASM9, m) {
                    @Override public void visitCode() {
                        super.visitCode();
                        Label fallback = new Label();
                        exact(m,0,owner,fallback);
                        if (set) {
                            m.visitVarInsn(ALOAD,1);
                            m.visitJumpInsn(IFNULL,fallback);
                            exact(m,1,owner,fallback);
                            m.visitVarInsn(ALOAD,1);
                            m.visitTypeInsn(CHECKCAST,owner);
                            m.visitVarInsn(ASTORE,2);
                        }
                        int fields = n*n + (n == 4 && set ? 1 : 0);
                        for (int i=0; i<fields; ++i) {
                            boolean flags = i == n*n;
                            String field = flags ? "properties" : "m"+(i/n)+(i%n);
                            String type = flags ? "I" : "F";
                            m.visitVarInsn(ALOAD,set ? 0 : 1);
                            if (!set) {
                                m.visitIntInsn(BIPUSH,i);
                                if (desc.equals("([FI)[F")) {
                                    m.visitVarInsn(ILOAD,2);
                                    m.visitInsn(IADD);
                                }
                            }
                            m.visitVarInsn(ALOAD,set ? 2 : 0);
                            m.visitFieldInsn(GETFIELD,owner,field,type);
                            if (set) m.visitFieldInsn(PUTFIELD,owner,field,type);
                            else m.visitInsn(FASTORE);
                        }
                        m.visitVarInsn(ALOAD,set ? 0 : 1);
                        m.visitInsn(ARETURN);
                        m.visitLabel(fallback);
                        // The original method begins here with the incoming locals.
                        if (r.readShort(6) >= V1_6) m.visitFrame(F_SAME,0,null,0,null);
                    }
                };
            }
        },0);
        if (changes[0] != 3) throw new IllegalStateException("Unexpected matrix copy overloads");
        Files.write(file,w.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]))) {
            patch(jar.getPath("/org/joml/Matrix4f.class"),4,
                "1eaa5621369741c338ecd98795dc849c2d86c94bcd537b34fa32ebd5c7c01f19");
            patch(jar.getPath("/org/joml/Matrix3f.class"),3,
                "ee11ecbcf3915eb4d64d227d25fb14bfaeba4e67f3ec63c4905aeac8de7694dd");
        }
    }
}
