import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.objectweb.asm.*;

// Target only the four scalar root calls in the packaged JOML 1.10.5.
// Leave trig, precision conversions, reciprocal and game physics untouched.
public final class InstallVectorRoots implements Opcodes {
    public static void main(String[] args) throws Exception {
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]))) {
            Path file = jar.getPath("/org/joml/Math.class");
            byte[] data = Files.readAllBytes(file);
            if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data))
                    .equals("0b6c59549e63236d53466134e24165481cfb47ed3096251b10467e2adf1fa23e"))
                throw new IllegalStateException("Unexpected JOML arithmetic");
            var reader = new ClassReader(data);
            var writer = new ClassWriter(reader, 0);
            int[] sites = {0};
            reader.accept(new ClassVisitor(ASM9, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] errors) {
                    var method = super.visitMethod(access, name, desc, sig, errors);
                    if (!name.equals("sqrt") && !name.equals("invsqrt")) return method;
                    return new MethodVisitor(ASM9, method) {
                        @Override public void visitMethodInsn(int op, String owner, String call, String type, boolean itf) {
                            if (op == INVOKESTATIC && owner.equals("java/lang/Math") && call.equals("sqrt") && type.equals("(D)D")) {
                                sites[0]++;
                                owner = "org/joml/VectorRoots";
                            }
                            super.visitMethodInsn(op, owner, call, type, itf);
                        }
                    };
                }
            }, 0);
            if (sites[0] != 4) throw new IllegalStateException("Unexpected root call sites");
            String helper = "org/joml/VectorRoots.class";
            Files.copy(Path.of(args[1], helper), jar.getPath("/" + helper));
            Files.write(file, writer.toByteArray());
        }
    }
}
