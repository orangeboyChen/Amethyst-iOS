import cpw.mods.jarhandling.SecureJar;
import net.neoforged.fml.loading.moddiscovery.ModFile;
import net.neoforged.fml.loading.modscan.Scanner;
import net.neoforged.neoforgespi.locating.*;
import java.nio.file.*;
import java.util.*;

public final class ModScanCheck {
    private static final class File extends ModFile {
        SecureJar.Status status;
        File(SecureJar jar) {
            super(jar, ignored -> null, IModFile.Type.MOD, ModFileDiscoveryAttributes.DEFAULT);
        }
        @Override public void setSecurityStatus(SecureJar.Status value) {
            super.setSecurityStatus(value);
            status = value;
        }
    }

    // Array-valued annotation members (e.g. Kotlin metadata) have
    // identity equality even between two runs of the stock scanner.
    private static boolean same(Object a, Object b) {
        if (Objects.deepEquals(a, b)) return true;
        if (a instanceof Map<?,?> x && b instanceof Map<?,?> y)
            return x.keySet().equals(y.keySet()) && x.keySet().stream().allMatch(k -> same(x.get(k), y.get(k)));
        if (a instanceof List<?> x && b instanceof List<?> y) {
            if (x.size() != y.size()) return false;
            for (int i=0; i<x.size(); i++) if (!same(x.get(i),y.get(i))) return false;
            return true;
        }
        if (a instanceof net.neoforged.neoforgespi.language.ModFileScanData.AnnotationData x &&
            b instanceof net.neoforged.neoforgespi.language.ModFileScanData.AnnotationData y)
            return x.annotationType().equals(y.annotationType()) && x.targetType()==y.targetType()
                && x.clazz().equals(y.clazz()) && x.memberName().equals(y.memberName())
                && same(x.annotationData(), y.annotationData());
        return false;
    }
    public static void main(String[] args) throws Exception {
        if (args.length > 1) {
            System.load(args[1]);
            var left = java.nio.ByteBuffer.allocateDirect(32);
            var right = java.nio.ByteBuffer.allocateDirect(32);
            var tooLarge = java.nio.ByteBuffer.allocateDirect(256 * 1024 + 1);
            if (ModScanCompare.equal(tooLarge, tooLarge) || !ModScanCompare.equal(left, right) || ModScanCompare.equal(left, right.put(31, (byte)1))
                    || ModScanCompare.equal(left, right.slice(0, 31))
                    || ModScanCompare.equal(left, java.nio.ByteBuffer.allocate(32))
                    || ModScanCompare.equal(null, right)) throw new AssertionError("direct buffers");
        }
        int classes = 0, annotations = 0, mods = 0;
        long cold = 0, cached = 0;
        try (var paths = Files.list(Path.of(args[0]))) {
            for (var path : paths.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) {
                var jar = SecureJar.from(path);
                try {
                    File file = new File(jar);
                    Scanner scanner = new Scanner(file);
                    System.setProperty("homelab.disableModScan", "true");
                    long start = System.nanoTime();
                    var original = scanner.scan();
                    cold += System.nanoTime() - start;
                    var status = file.status;
                    file.status = null;
                    System.clearProperty("homelab.disableModScan");
                    start = System.nanoTime();
                    var indexed = scanner.scan();
                    cached += System.nanoTime() - start;
                    if (status == null || file.status != status ||
                            !original.getIModInfoData().equals(indexed.getIModInfoData()) ||
                            !List.copyOf(original.getClasses()).equals(List.copyOf(indexed.getClasses())) ||
                            !same(List.copyOf(original.getAnnotations()), List.copyOf(indexed.getAnnotations())))
                        throw new AssertionError(path.toString());
                    classes += original.getClasses().size();
                    annotations += original.getAnnotations().size();
                    mods++;
                } finally { jar.close(); }
            }
        }
        System.out.printf("PASS %d mods, %d classes, %d annotations, %.1f ms vs %.1f ms%n",
            mods, classes, annotations, cold/1e6, cached/1e6);
    }
}
