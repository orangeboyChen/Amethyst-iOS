import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import net.neoforged.fml.loading.modscan.*;
import net.neoforged.neoforgespi.language.ModFileScanData.*;
import org.objectweb.asm.*;

// Host only. Use the pinned FML visitor itself to select and order records.
public final class ModScanIndex implements Opcodes {
    private static final String PREFIX = "net/neoforged/fml/loading/modscan/";
    private static final String CACHE = PREFIX + "ModScanCache";
    private static final String SOURCE = "cpw/mods/niofs/union/ModScanSource.class";
    private static final String RESULT = "Lnet/neoforged/neoforgespi/language/ModFileScanData;";

    private static void writeValue(DataOutputStream out, Object value) throws IOException {
        switch (value) {
            case String s -> { out.writeByte('s'); out.writeUTF(s); }
            case ModAnnotation.EnumHolder e -> { out.writeByte('e'); out.writeUTF(e.desc()); out.writeUTF(e.value()); }
            case Type t -> { out.writeByte('c'); out.writeUTF(t.getDescriptor()); }
            case Integer i -> { out.writeByte('i'); out.writeInt(i); }
            case Boolean b -> { out.writeByte('z'); out.writeBoolean(b); }
            case ArrayList<?> list when list.size() <= 65535 -> {
                out.writeByte('[');
                out.writeShort(list.size());
                for (Object element : list) writeValue(out, element);
            }
            case null, default -> throw new UnsupportedOperationException();
        }
    }

    private static byte[] record(String path, InputStream stream) throws IOException {
        ClassReader reader = new ClassReader(stream);
        if (!path.equals(reader.getClassName() + ".class")) return null;
        var visitor = new ModClassVisitor();
        reader.accept(visitor, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
        Set<AnnotationData> records = new LinkedHashSet<>();
        visitor.buildData(new HashSet<>(), records);
        if (records.size() > 65535) return null;
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeUTF(reader.getClassName());
        out.writeUTF(Objects.requireNonNullElse(reader.getSuperName(), ""));
        String[] interfaces = reader.getInterfaces();
        out.writeShort(interfaces.length);
        for (var name : interfaces) out.writeUTF(name);
        out.writeShort(records.size());
        for (var a : records) {
            out.writeUTF(a.annotationType().getDescriptor());
            out.writeUTF(a.targetType().name());
            out.writeUTF(a.memberName());
            out.writeShort(a.annotationData().size());
            for (var entry : a.annotationData().entrySet()) {
                out.writeUTF(entry.getKey());
                writeValue(out, entry.getValue());
            }
        }
        return bytes.toByteArray();
    }

    private static int index(Path mod, FileSystem loader) throws IOException {
        var entries = new ArrayList<byte[]>();
        try (var zip = new ZipFile(mod.toFile())) {
            Set<String> seen = new HashSet<>();
            var files = zip.entries();
            while (files.hasMoreElements()) {
                var file = files.nextElement();
                String name = file.getName();
                if (!name.endsWith(".class")) continue;
                if (!seen.add(name) || name.startsWith("META-INF/versions/")) return 0;
                try (var stream = zip.getInputStream(file)) {
                    byte[] data = record(name, stream);
                    if (data != null) entries.add(data);
                } catch (IllegalArgumentException | UnsupportedOperationException | UTFDataFormatException ignored) {
                    // Unrepresentable entries still go through Scanner.fileVisitor.
                }
            }
        }
        if (entries.isEmpty()) return 0;
        var file = loader.getPath("/" + PREFIX + "scan-" + mod.getFileName() + ".bin");
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            out.writeInt(entries.size());
            for (var bytes : entries) out.write(bytes);
        }
        return entries.size();
    }

    private static void install(Path scanner) throws Exception {
        byte[] data = Files.readAllBytes(scanner);
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        if (!sha.equals("fd6d50099db9a3f7c3216b28534d073f21b8ea32f60414d0db50d76ef5050c45"))
            throw new IOException("Expected FML 4.0.45 Scanner");
        ClassReader reader = new ClassReader(data);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        String owner = reader.getClassName();
        String field = "homelab$scan";
        writer.visitField(ACC_PRIVATE | ACC_SYNTHETIC, field, "L" + CACHE + ";", null, null).visitEnd();
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] errors) {
                var method = super.visitMethod(access, name, desc, sig, errors);
                if (!name.equals("fileVisitor") && !name.equals("scan")) return method;
                return new MethodVisitor(ASM9, method) {
                    @Override public void visitCode() {
                        super.visitCode();
                        mv.visitVarInsn(ALOAD, 0);
                        if (name.equals("scan")) {
                            mv.visitInsn(ACONST_NULL);
                            mv.visitFieldInsn(PUTFIELD, owner, field, "L" + CACHE + ";");
                            return;
                        }
                        var ready = new Label();
                        var fallback = new Label();
                        mv.visitFieldInsn(GETFIELD, owner, field, "L" + CACHE + ";");
                        mv.visitJumpInsn(IFNONNULL, ready);
                        mv.visitVarInsn(ALOAD, 0);
                        mv.visitVarInsn(ALOAD, 1);
                        mv.visitMethodInsn(INVOKESTATIC, CACHE, "open", "(Ljava/nio/file/Path;)L" + CACHE + ";", false);
                        mv.visitFieldInsn(PUTFIELD, owner, field, "L" + CACHE + ";");
                        mv.visitLabel(ready);
                        mv.visitFrame(F_SAME, 0, null, 0, null);
                        mv.visitVarInsn(ALOAD, 0);
                        mv.visitFieldInsn(GETFIELD, owner, field, "L" + CACHE + ";");
                        mv.visitVarInsn(ALOAD, 1);
                        mv.visitVarInsn(ALOAD, 2);
                        mv.visitMethodInsn(INVOKEVIRTUAL, CACHE, "apply", "(Ljava/nio/file/Path;" + RESULT + ")Z", false);
                        mv.visitJumpInsn(IFEQ, fallback);
                        mv.visitInsn(RETURN);
                        mv.visitLabel(fallback);
                        mv.visitFrame(F_SAME, 0, null, 0, null);
                    }
                };
            }
        }, 0);
        Files.write(scanner, writer.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        Path helpers = Path.of(args[3]);
        try (var mods = Files.list(Path.of(args[0]));
             var loader = FileSystems.newFileSystem(Path.of(args[1]));
             var sjh = FileSystems.newFileSystem(Path.of(args[2]))) {
            install(loader.getPath("/" + PREFIX + "Scanner.class"));
            Files.copy(helpers.resolve(SOURCE), sjh.getPath("/" + SOURCE));
            Files.copy(helpers.resolve(CACHE + ".class"), loader.getPath("/" + CACHE + ".class"));
            int total = 0;
            for (var mod : mods.filter(p -> p.toString().endsWith(".jar")).sorted().toList())
                total += index(mod, loader);
            System.out.println("Indexed " + total + " FML class records");
        }
    }
}
