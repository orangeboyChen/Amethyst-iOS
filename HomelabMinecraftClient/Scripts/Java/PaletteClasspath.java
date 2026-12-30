import java.nio.file.*;
import java.util.Map;
import org.objectweb.asm.*;

// Sodium's bundled access transformer exposes PalettedContainer.Data in game.
// Mirror that visibility only in javac's scratch directory, never in the client JAR.
class PaletteClasspath implements Opcodes {
    public static void main(String[] args) throws Exception {
        String base = "net/minecraft/world/level/chunk/PalettedContainer";
        try (var jar = FileSystems.newFileSystem(Path.of(args[0]), Map.of())) {
            for (String type : new String[]{base, base+"$Data"}) {
                ClassReader reader = new ClassReader(Files.readAllBytes(jar.getPath("/"+type+".class")));
                ClassWriter writer = new ClassWriter(reader, 0);
                reader.accept(new ClassVisitor(ASM9, writer) {
                    @Override public void visit(int v, int access, String name, String sig, String parent, String[] interfaces) {
                        super.visit(v, access | ACC_PUBLIC, name, sig, parent, interfaces);
                    }
                    @Override public void visitInnerClass(String name, String outer, String simple, int access) {
                        super.visitInnerClass(name, outer, simple, name.equals(base+"$Data") ? access | ACC_PUBLIC : access);
                    }
                }, 0);
                Path dest = Path.of(args[1],type+".class");
                Files.createDirectories(dest.getParent());
                Files.write(dest, writer.toByteArray());
            }
        }
    }
}
