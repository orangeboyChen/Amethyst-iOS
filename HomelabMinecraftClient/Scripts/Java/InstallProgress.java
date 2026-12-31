import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.objectweb.asm.*;

// Observe only ModLoader's own lifecycle tasks. Keep all mod JARs and
// the host Minecraft installation unchanged.
public final class InstallProgress extends ClassVisitor implements Opcodes {
    private static final String HELPER = "net/neoforged/fml/HomelabProgress";
    private int phases, activations;

    private InstallProgress(ClassWriter writer) { super(ASM9, writer); }

    @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                String signature, String[] errors) {
        MethodVisitor code = super.visitMethod(access, name, desc, signature, errors);
        boolean phase = name.equals("runInitTask") || name.equals("dispatchParallelTask");
        if (phase && ((access & ACC_STATIC) == 0 || !desc.startsWith("(Ljava/lang/String;")))
            throw new IllegalStateException("Unexpected FML task descriptor");
        return new MethodVisitor(ASM9, code) {
            @Override public void visitCode() {
                super.visitCode();
                if (phase) {
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitMethodInsn(INVOKESTATIC, HELPER, "phase", "(Ljava/lang/String;)V", false);
                    phases++;
                }
            }
            @Override public void visitMethodInsn(int op, String owner, String method, String type, boolean itf) {
                if (owner.equals("net/neoforged/fml/ModLoadingContext") && method.equals("setActiveContainer")
                        && type.equals("(Lnet/neoforged/fml/ModContainer;)V")) {
                    mv.visitInsn(DUP);
                    mv.visitMethodInsn(INVOKESTATIC, HELPER, "active", type, false);
                    activations++;
                }
                super.visitMethodInsn(op, owner, method, type, itf);
            }
        };
    }

    public static void main(String[] args) throws Exception {
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]), Map.of())) {
            Path file = jar.getPath("/net/neoforged/fml/ModLoader.class");
            ClassReader reader = new ClassReader(Files.readAllBytes(file));
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            InstallProgress progress = new InstallProgress(writer);
            reader.accept(progress, 0);
            if (progress.phases != 2 || progress.activations < 2)
                throw new IllegalStateException("Unsupported FML lifecycle");
            Files.copy(Path.of(args[1], HELPER + ".class"), jar.getPath("/" + HELPER + ".class"));
            Files.write(file, writer.toByteArray());
        }
    }
}
