package com.nowcent.homelab.minecraftclient.performance;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.CRC32;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

// Only the two pure getShape implementations are eligible. Never serialize
// a registry ID, a world, a Java object graph, or a server-supplied tag.
public final class LeafCache {
    private static final Path FILE = Path.of("cache", "homelab-leaf-v1.bin");
    private static final int MAX_BYTES = 8 << 20;
    private static final Map<String, VoxelShape> computed = new ConcurrentHashMap<>();
    private static final AtomicInteger hits = new AtomicInteger();
    private static final CompletableFuture<Map<String, VoxelShape>> preload =
        CompletableFuture.supplyAsync(LeafCache::read);

    public static void start() {
        // Class initialization submits the read once, before mod registration.
    }

    public static VoxelShape lookup(String layer, BlockState state) {
        Map<String, VoxelShape> shapes = preload.getNow(Map.of());
        if (shapes.isEmpty()) return null;
        VoxelShape value = shapes.get(layer + state);
        if (value != null) hits.incrementAndGet();
        return value;
    }

    public static void remember(String layer, BlockState state, VoxelShape shape) {
        computed.putIfAbsent(layer + state, shape);
    }

    private static Map<String, VoxelShape> read() {
        try {
            if (!Files.exists(FILE) || Files.size(FILE) > MAX_BYTES) return Map.of();
            byte[] bytes = Files.readAllBytes(FILE);
            DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes));
            long checksum = input.readLong();
            CRC32 crc = new CRC32();
            crc.update(bytes, 8, bytes.length - 8);
            if (checksum != crc.getValue() || !input.readUTF().equals(LeafVersion.ID)) return Map.of();
            int count = input.readInt();
            if (count <= 0 || count > 8192) return Map.of();
            Map<String, VoxelShape> result = new HashMap<>();
            for (int i = 0; i < count; i++) {
                result.put(input.readUTF(), LeafGeometry.read(input));
            }
            if (input.available() != 0 || result.size() != count) return Map.of();
            System.err.println("[HOMELAB] preloaded shapes=" + count);
            return result;
        } catch (IOException | RuntimeException error) {
            System.err.println("[HOMELAB] ignoring invalid shape cache: " + error.getClass().getSimpleName());
            return Map.of();
        }
    }

    public static void saveAsync() {
        System.err.println("[HOMELAB] shape hits=" + hits.get() + " computed=" + computed.size());
        if (computed.isEmpty()) return;
        preload.thenAcceptAsync(previous -> {
            Map<String, VoxelShape> all = new HashMap<>(previous);
            all.putAll(computed);
            Path temp = null;
            try {
                var bytes = new ByteArrayOutputStream();
                var out = new DataOutputStream(bytes);
                out.writeUTF(LeafVersion.ID);
                out.writeInt(all.size());
                for (var entry : all.entrySet()) {
                    out.writeUTF(entry.getKey());
                    LeafGeometry.write(out, entry.getValue());
                    if (bytes.size() > MAX_BYTES - 8) return;
                }
                CRC32 crc = new CRC32();
                crc.update(bytes.toByteArray());
                Files.createDirectories(FILE.getParent());
                temp = Files.createTempFile(FILE.getParent(), "leaf", ".tmp");
                try (var file = new DataOutputStream(Files.newOutputStream(temp))) {
                    file.writeLong(crc.getValue());
                    bytes.writeTo(file);
                }
                Files.move(temp, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                System.err.println("[HOMELAB] saved shapes=" + all.size() + " bytes=" + (bytes.size() + 8));
            } catch (IOException | RuntimeException error) {
                System.err.println("[HOMELAB] shape cache write failed: " + error.getClass().getSimpleName());
            } finally {
                if (temp != null) {
                    try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
                }
            }
        });
    }
}
