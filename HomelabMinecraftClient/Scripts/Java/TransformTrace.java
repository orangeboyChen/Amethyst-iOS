package cpw.mods.modlauncher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;

// Included only in explicitly instrumented simulator builds. Never substitute
// class bytes: ModLauncher and mixin plugins have stateful loading hooks.
final class TransformTrace {
    private static final Set<String> targets = Set.of(
        "net.minecraft.world.entity.Entity", "net.minecraft.world.entity.item.ItemEntity",
        "net.minecraft.world.level.Level", "net.minecraft.client.multiplayer.ClientLevel",
        "net.minecraft.client.multiplayer.ClientChunkCache", "net.minecraft.world.level.BlockCollisions",
        "net.minecraft.client.renderer.LevelRenderer", "net.minecraft.client.gui.Gui",
        "net.minecraft.client.renderer.blockentity.SignRenderer",
        "net.minecraft.client.renderer.blockentity.ChestRenderer",
        "net.minecraft.client.model.geom.ModelPart",
        "net.minecraft.client.renderer.entity.PaintingRenderer",
        "net.neoforged.neoforge.common.CommonHooks",
        "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
    private static final ThreadLocal<long[]> nested = ThreadLocal.withInitial(() -> new long[1]);
    private static int total, changed, mods, changedMods;
    private static long nanos, rewritten, modTime;
    private static final boolean capture = "1".equals(System.getenv("HOMELAB_CAPTURE"));

    static byte[] transform(ClassTransformer loader, byte[] bytes, String name, String reason) {
        long[] child = nested.get();
        long prior = child[0];
        child[0] = 0;
        long start = System.nanoTime();
        try {
            byte[] result = loader.transform(bytes, name, reason);
            long cost = System.nanoTime() - start - child[0];
            boolean updated = !Arrays.equals(bytes, result);
            boolean game = name.startsWith("net.minecraft.") || name.startsWith("com.mojang.");
            synchronized (TransformTrace.class) {
                total++;
                nanos += cost;
                if (updated) { changed++; rewritten += cost; }
                if (!game) { mods++; modTime += cost; if (updated) changedMods++; }
                if (total % 1000 == 0)
                    System.err.println("[Transform] calls=" + total + " changed=" + changed +
                        " ms=" + nanos / 1000000 + " changedMs=" + rewritten / 1000000 +
                        " other=" + mods + " otherChanged=" + changedMods + " otherMs=" + modTime / 1000000);
            }
            if (capture && "classloading".equals(reason) && targets.contains(name) && result != null) {
                try {
                    Path dir = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "transform-samples"));
                    Files.write(dir.resolve(name + ".class"), result);
                    System.err.println("[TransformSample] " + name + " bytes=" + result.length);
                } catch (java.io.IOException ignored) {
                    System.err.println("[TransformSample] write failed");
                }
            }
            return result;
        } finally {
            child[0] = prior + System.nanoTime() - start;
        }
    }
}
