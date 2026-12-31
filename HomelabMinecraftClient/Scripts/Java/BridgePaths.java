import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

// The upstream launcher loads its main executable. In this app the same JNI
// entry points live in an embedded framework. Only change staged JARs.
public final class BridgePaths extends ClassVisitor {
    private boolean found;

    private BridgePaths(ClassWriter writer) {
        super(Opcodes.ASM9, writer);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] errors) {
        var method = super.visitMethod(access, name, desc, sig, errors);
        if ("findFile".equals(name) && "(Ljava/lang/String;Ljava/lang/String;)Ljava/nio/file/Path;".equals(desc)) {
            // LWJGL uses the same resolver for System.load and dlopen. Preserve
            // its platform naming and search path, only map the final filename.
            found = true;
            return new MethodVisitor(api, method) {
                @Override public void visitCode() {
                    super.visitCode();
                    mv.visitVarInsn(Opcodes.ALOAD, 1);
                    mv.visitLdcInsn("^(lib(?:lwjgl(?:_[a-z0-9]+)?|openal|freetype|tinygl4angle))[.]dylib$");
                    mv.visitLdcInsn("$1.framework/$1");
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "replaceFirst",
                        "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false);
                    mv.visitVarInsn(Opcodes.ASTORE, 1);
                }
            };
        }
        return new MethodVisitor(api, method) {
            @Override public void visitLdcInsn(Object value) {
                if ("/AngelAuraAmethyst".equals(value)) {
                    value = "/Frameworks/HomelabBridge.framework/HomelabBridge";
                    found = true;
                }
                super.visitLdcInsn(value);
            }
        };
    }

    private static void update(Path jar, String... names) throws Exception {
        try (var fs = FileSystems.newFileSystem(jar, Map.of())) {
            for (String name : names) {
                Path file = fs.getPath(name + ".class");
                var reader = new ClassReader(Files.readAllBytes(file));
                var writer = new ClassWriter(0);
                var visitor = new BridgePaths(writer);
                reader.accept(visitor, 0);
                if (!visitor.found) throw new IllegalStateException("Unexpected bridge path in " + name);
                Files.write(file, writer.toByteArray());
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path libs = Path.of(args[0]);
        update(libs.resolve("lwjgl.jar"), "org/lwjgl/glfw/GLFW", "org/lwjgl/system/Library");
        update(libs.resolve("launcher.jar"), "net/kdt/pojavlaunch/uikit/UIKit",
               "com/mojang/text2speech/NarratorOSX");
    }
}
