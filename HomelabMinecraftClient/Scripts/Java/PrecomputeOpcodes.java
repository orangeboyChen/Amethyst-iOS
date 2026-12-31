import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.util.Bytecode;

// Run only on the build host. Mixin's diagnostic names are constant for the
// bundled ASM version. Resolve them once instead of reflecting per instruction.
public final class PrecomputeOpcodes extends ClassVisitor implements Opcodes {
    private boolean patched;

    private PrecomputeOpcodes(ClassWriter writer) {
        super(ASM9, writer);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] errors) {
        MethodVisitor method = super.visitMethod(access, name, desc, signature, errors);
        if (!name.equals("getOpcodeName") || !desc.equals("(I)Ljava/lang/String;")) return method;
        patched = true;
        return new MethodVisitor(ASM9, method) {
            @Override public void visitCode() {
                super.visitCode();
                Label original = new Label();
                Label[] cases = new Label[256];
                for (int i = 0; i < cases.length; i++) cases[i] = new Label();
                mv.visitVarInsn(ILOAD, 0);
                mv.visitTableSwitchInsn(0, cases.length - 1, original, cases);
                for (int i = 0; i < cases.length; i++) {
                    mv.visitLabel(cases[i]);
                    mv.visitFrame(F_SAME, 0, null, 0, null);
                    mv.visitLdcInsn(Bytecode.getOpcodeName(i));
                    mv.visitInsn(ARETURN);
                }
                // Leave pseudo instructions and future opcodes to Mixin.
                mv.visitLabel(original);
                mv.visitFrame(F_SAME, 0, null, 0, null);
            }
        };
    }

    public static void main(String[] args) throws Exception {
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]), Map.of())) {
            Path file = jar.getPath("/org/spongepowered/asm/util/Bytecode.class");
            ClassReader reader = new ClassReader(Files.readAllBytes(file));
            ClassWriter writer = new ClassWriter(reader, 0);
            var table = new PrecomputeOpcodes(writer);
            reader.accept(table, 0);
            if (!table.patched) throw new IllegalStateException("Unsupported Mixin opcode lookup");
            Files.write(file, writer.toByteArray());
        }
    }
}
