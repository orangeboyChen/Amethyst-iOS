import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.objectweb.asm.*;

public final class InstallTrace implements Opcodes {
    private static final String PKG = "cpw/mods/modlauncher/";
    public static void main(String[] args) throws Exception {
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]), Map.of())) {
            Path file = jar.getPath("/" + PKG + "TransformingClassLoader.class");
            var reader = new ClassReader(Files.readAllBytes(file));
            var writer = new ClassWriter(reader, 0);
            int[] hits = {0};
            reader.accept(new ClassVisitor(ASM9, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                          String signature, String[] exceptions) {
                    var method = super.visitMethod(access, name, desc, signature, exceptions);
                    if (!name.equals("maybeTransformClassBytes")) return method;
                    return new MethodVisitor(ASM9, method) {
                        @Override public void visitMethodInsn(int op, String owner, String call, String type, boolean itf) {
                            if (op == INVOKEVIRTUAL && owner.equals(PKG + "ClassTransformer") &&
                                call.equals("transform") && type.equals("([BLjava/lang/String;Ljava/lang/String;)[B")) {
                                hits[0]++;
                                super.visitMethodInsn(INVOKESTATIC, PKG + "TransformTrace", call,
                                    "(L" + owner + ";" + type.substring(1), false);
                            } else super.visitMethodInsn(op, owner, call, type, itf);
                        }
                    };
                }
            }, 0);
            if (hits[0] != 1) throw new IllegalStateException("Unexpected ModLauncher");
            String helper = PKG + "TransformTrace.class";
            Files.copy(Path.of(args[1], helper), jar.getPath("/" + helper));
            Files.write(file, writer.toByteArray());
        }
    }
}
