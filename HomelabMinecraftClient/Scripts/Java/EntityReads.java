import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Build-time only. Zero has no inliner, so even the record getter and private
// array lookup enter the interpreter on every entity flag or health read.
// Keep DataItem.getValue virtual. Preserve all writes, callbacks and dirty flags.
final class EntityReads implements Opcodes {
    private static final String BASE = "net/minecraft/network/syncher/";
    private static final String KEY = BASE + "EntityDataAccessor";
    private static final String DATA = BASE + "SynchedEntityData";
    private static final String ITEMS = "[L"+DATA+"$DataItem;";

    private static ClassNode load(Path file, String digest) throws Exception {
        var meta = file.getFileSystem().getPath("/META-INF");
        if (Files.exists(meta)) try (var entries = Files.list(meta)) {
            if (entries.anyMatch(p -> p.toString().toUpperCase(Locale.ROOT).matches(".*[.](SF|RSA|DSA|EC)")))
                throw new IllegalArgumentException("Signed entity archive");
        }
        byte[] bytes = Files.readAllBytes(file);
        if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(digest))
            throw new IllegalStateException("Unexpected entity bytecode "+file);
        var node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static void save(Path path, ClassNode node) throws Exception {
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        Files.write(path, writer.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected staged client and NeoForge jars");
        try (var client = FileSystems.newFileSystem(Path.of(args[0]));
             var neo = FileSystems.newFileSystem(Path.of(args[1]))) {
            var keyPath = client.getPath("/"+KEY+".class");
            var dataPath = neo.getPath("/"+DATA+".class");
            var key = load(keyPath,"746339eaa74f335c764b0e36e329f18294f44698665ef0605f976bb807df9c2c");
            var data = load(dataPath,"63f5242cb319aa84f1299c9933a8137797322fd1ced94d14568484462bdcafa8");
            // Only package peers need access. Keep the record and its id final,
            // and retain the original public accessor for every other caller.
            key.fields.stream().filter(f -> f.name.equals("id") && f.desc.equals("I"))
                .findFirst().orElseThrow().access &= ~ACC_PRIVATE;
            int lookups = 0, ids = 0;
            for (var method : data.methods) {
                for (var i : method.instructions.toArray()) {
                    if (!(i instanceof MethodInsnNode c)) continue;
                    var ops = method.instructions;
                    if (c.owner.equals(KEY) && c.name.equals("id") && c.desc.equals("()I")) {
                        ops.set(i, new FieldInsnNode(GETFIELD,KEY,"id","I"));
                        ids++;
                        continue;
                    }
                    if (!c.owner.equals(DATA) || !c.name.equals("getItem")) continue;
                    if (!(i.getPrevious() instanceof VarInsnNode v && v.getOpcode() == ALOAD && v.var == 1))
                        throw new IllegalStateException("Unexpected accessor load");
                    // The original stack is [this, accessor]. Load itemsById
                    // before id, retaining the original null/bounds checks.
                    ops.insertBefore(i.getPrevious(), new FieldInsnNode(GETFIELD,DATA,"itemsById",ITEMS));
                    ops.insertBefore(i, new FieldInsnNode(GETFIELD,KEY,"id","I"));
                    ops.set(i, new InsnNode(AALOAD));
                    lookups++;
                }
            }
            if (lookups != 2 || ids != 2) throw new IllegalStateException("Unexpected entity lookup count");
            save(keyPath,key);
            save(dataPath,data);
        }
    }
}
