package net.neoforged.fml.loading.modscan;

import cpw.mods.niofs.union.ModScanSource;
import java.io.*;
import java.lang.invoke.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.lang.annotation.ElementType;
import java.nio.file.*;
import java.util.*;
import net.neoforged.neoforgespi.language.ModFileScanData;
import net.neoforged.neoforgespi.language.ModFileScanData.*;
import org.objectweb.asm.Type;

// One instance per FML scanner. Only substitute the result of the ASM
// visitor, never the actual walk, verification or mod discovery callbacks.
final class ModScanCache {
    private static final boolean TRACE = Boolean.getBoolean("homelab.traceModScan")
        || "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static final MethodHandle EQUAL = comparator();
    private final FileSystem view;
    private int hits;

    private static MethodHandle comparator() {
        try {
            Class<?> helper = ClassLoader.getSystemClassLoader().loadClass("ModScanCompare");
            return MethodHandles.publicLookup().findStatic(helper, "equal",
                MethodType.methodType(boolean.class, ByteBuffer.class, ByteBuffer.class));
        } catch (ReflectiveOperationException absent) { return null; }
    }

    private static boolean identical(Path file, Path bundled) throws IOException {
        if (EQUAL == null) return Files.mismatch(file, bundled) == -1;
        // Bound native reads to one direct-buffer chunk. File paths remain
        // Java-side and a short read simply falls back to the original scan.
        try (var a = FileChannel.open(file); var b = FileChannel.open(bundled)) {
            long size = a.size();
            if (size <= 0 || size != b.size()) return false;
            int window = (int)Math.min(256 * 1024, size);
            var left = ByteBuffer.allocateDirect(window);
            var right = ByteBuffer.allocateDirect(window);
            for (long pos = 0; pos < size; pos += window) {
                int len = (int)Math.min(window, size - pos);
                if (a.read(left.clear().limit(len)) != len || b.read(right.clear().limit(len)) != len)
                    return false;
                try {
                    if (!(boolean)EQUAL.invokeExact(left.slice(0, len), right.slice(0, len))) return false;
                } catch (UnsatisfiedLinkError unavailable) {
                    return Files.mismatch(file, bundled) == -1;
                } catch (Throwable error) {
                    if (error instanceof Error fatal) throw fatal;
                    return false;
                }
            }
            return a.size() == size && b.size() == size;
        }
    }
    private final Map<String, ClassData> classes = new HashMap<>();
    private final Map<String, List<AnnotationData>> annotations = new HashMap<>();

    private ModScanCache(FileSystem view) { this.view = view; }

    static ModScanCache open(Path entry) {
        FileSystem view = entry.getFileSystem();
        ModScanCache cache = new ModScanCache(view);
        String base = System.getProperty("libraryDirectory");
        if (base == null || Boolean.getBoolean("homelab.disableModScan")) return cache;
        try {
            Path file = ModScanSource.single(view);
            if (file == null) return cache;
            Path bundled = Path.of(base).resolveSibling("mods").resolve(file.getFileName());
            // The live mods directory is user-writable. Size, timestamp and
            // archive name alone cannot establish that the bytes match.
            if (!Files.isRegularFile(bundled) || !Files.isRegularFile(file)
                    || !identical(file, bundled)) return cache;
            try (var resource = ModScanCache.class.getResourceAsStream("scan-" + file.getFileName() + ".bin")) {
                if (resource == null) return cache;
                cache.read(new DataInputStream(new BufferedInputStream(resource)));
            }
            if (TRACE)
                System.err.println("Indexed mod classes: " + file.getFileName() + " " + cache.classes.size());
        } catch (IOException | RuntimeException unavailable) {
            return new ModScanCache(view);
        }
        return cache;
    }

    boolean apply(Path entry, ModFileScanData result) {
        if (view != entry.getFileSystem() || classes.isEmpty()) return false;
        String name = entry.toString();
        if (name.startsWith("/")) name = name.substring(1);
        ClassData type = classes.get(name);
        if (type == null) return false;
        if (TRACE && ++hits == classes.size())
            System.err.println("Mod scan hits: " + ModScanSource.single(view).getFileName() + " " + hits);
        result.getClasses().add(type);
        List<AnnotationData> records = annotations.get(name);
        if (records != null) result.getAnnotations().addAll(records);
        return true;
    }

    private void read(DataInputStream in) throws IOException {
        for (int remaining = in.readInt(); remaining > 0; remaining--) {
            String name = in.readUTF();
            Type type = Type.getObjectType(name);
            String key = name + ".class";
            String parent = in.readUTF();
            Set<Type> interfaces = new HashSet<>();
            for (int i = in.readUnsignedShort(); i > 0; i--) interfaces.add(Type.getObjectType(in.readUTF()));
            classes.put(key, new ClassData(type, parent.isEmpty() ? null : Type.getObjectType(parent), interfaces));
            int count = in.readUnsignedShort();
            if (count == 0) continue;
            List<AnnotationData> records = new ArrayList<>(count);
            annotations.put(key, records);
            for (int i = 0; i < count; i++) {
                Type annotation = Type.getType(in.readUTF());
                ElementType target = ElementType.valueOf(in.readUTF());
                String member = in.readUTF();
                Map<String, Object> values = new HashMap<>();
                for (int n = in.readUnsignedShort(); n > 0; n--) values.put(in.readUTF(), readValue(in));
                records.add(new AnnotationData(annotation, target, type, member, values));
            }
        }
        if (in.read() != -1) throw new IOException("Unexpected mod index length");
    }

    private static Object readValue(DataInputStream in) throws IOException {
        return switch (in.readUnsignedByte()) {
            case 's' -> in.readUTF();
            case 'e' -> new ModAnnotation.EnumHolder(in.readUTF(), in.readUTF());
            case 'c' -> Type.getType(in.readUTF());
            case 'i' -> in.readInt();
            case 'z' -> in.readBoolean();
            case '[' -> {
                var list = new ArrayList<>();
                for (int n = in.readUnsignedShort(); n > 0; n--) list.add(readValue(in));
                yield list;
            }
            default -> throw new IOException("Invalid mod annotation value");
        };
    }
}
