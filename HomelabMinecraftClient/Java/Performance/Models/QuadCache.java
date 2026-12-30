package com.nowcent.homelab.minecraftclient.performance;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.zip.CRC32;

import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.ExtraFaceData;
import org.joml.Vector3f;

import static java.lang.Float.floatToRawIntBits;

// Pinned NeoForge 1.21.1. Store vertex words and facing only. Atlas sprites,
// tint, light overrides and model instances must belong to the current reload.
public final class QuadCache {
    private static final int KEY = 25, WORDS = KEY + 1 + 32, LIMIT = 262144;
    private static final Path FILE = Path.of("cache", "homelab-quad-v1.bin");
    private static final boolean VERIFY = Boolean.getBoolean("homelab.verifyQuads");
    private static final ThreadLocal<QuadCache> ACTIVE = new ThreadLocal<>();
    private static CompletableFuture<Store> preload = Boolean.getBoolean("homelab.disableQuadCache")
        ? null : CompletableFuture.supplyAsync(Store::read);
    private final Store store;
    private final IdentityHashMap<Object,Integer> rotations = new IdentityHashMap<>();
    private final Direction[] directions = Direction.values();
    private final int[] key = new int[KEY];
    private final float[] geometry = new float[KEY];
    private MethodHandle lookup;
    private int hits, missed, skipped, loaded, nativeHits;

    private static MethodHandle findLookup() {
        if (Boolean.getBoolean("homelab.disableNativeQuads")) return null;
        try {
            Class<?> bridge = ClassLoader.getSystemClassLoader().loadClass("QuadLookup");
            var type = MethodType.methodType(int.class, int[].class, int[].class, float[].class, int[].class);
            return MethodHandles.publicLookup().findStatic(bridge, "slot", type);
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    private int findSlot() {
        if (lookup != null) {
            try {
                int slot = (int)lookup.invokeExact(store.table, store.data, geometry, key);
                if (slot >= 0) {
                    nativeHits++;
                    return slot;
                }
            } catch (Throwable unavailable) {
                if (unavailable instanceof VirtualMachineError fatal) throw fatal;
                lookup = null;
            }
        }
        // Only the original Java implementation can add a record on a miss.
        for (int i = 0; i < 10; ++i) key[i] = floatToRawIntBits(geometry[i]);
        for (int i = 11; i < 16; ++i) key[i] = floatToRawIntBits(geometry[i]);
        for (int i = 21; i < 25; ++i) key[i] = floatToRawIntBits(geometry[i]);
        return store.slot(key);
    }

    private QuadCache(Store store) {
        this.store = store;
        loaded = store.count;
        if (loaded > 0) lookup = findLookup();
        for (var r : BlockModelRotation.values()) rotations.put(r.getRotation(), r.ordinal());
    }

    public static void start() {} // Launch asynchronous indexing before resource loading.

    public static synchronized void begin() {
        // Only the first resource load may publish a cache. Other reloads and
        // independent model loaders never mutate a store being saved.
        if (preload == null) return;
        Store store = preload.getNow(null);
        preload = null; // Let all vertex words and the index go after loading.
        ACTIVE.set(new QuadCache(store == null ? new Store() : store));
    }

    public static void end(boolean complete) {
        var cache = ACTIVE.get();
        ACTIVE.remove();
        if (cache == null) return;
        System.err.println("[HOMELAB] quads loaded=" + cache.loaded + " hits=" + cache.hits
            + " baked=" + cache.missed + " skipped=" + cache.skipped + " verify=" + VERIFY + " nativeHits=" + cache.nativeHits);
        if (complete && cache.store.count > cache.loaded)
            CompletableFuture.runAsync(cache.store::write);
    }

    public static BakedQuad bake(FaceBakery baker, Vector3f from, Vector3f to, BlockElementFace face,
            TextureAtlasSprite sprite, Direction side, ModelState state, BlockElementRotation rot, boolean shade) {
        var c = ACTIVE.get();
        if (c == null || baker.getClass() != FaceBakery.class ||
                !c.encode(from, to, face, sprite, side, state, rot, shade)) {
            if (c != null) c.skipped++;
            return baker.bakeQuad(from, to, face, sprite, side, state, rot, shade);
        }
        Store s = c.store;
        int slot = c.findSlot();
        int index = s.table[slot] - 1;
        if (index >= 0) {
            int offset = index * WORDS + KEY;
            var facing = c.directions[s.data[offset]];
            int[] vertices = Arrays.copyOfRange(s.data, offset + 1, offset + 33);
            if (VERIFY) {
                var original = baker.bakeQuad(from, to, face, sprite, side, state, rot, shade);
                if (!Arrays.equals(vertices, original.getVertices()) || facing != original.getDirection()
                        || original.getTintIndex() != face.tintIndex() || original.isShade() != shade
                        || !original.hasAmbientOcclusion() || original.getSprite() != sprite)
                    throw new AssertionError("Cached face differs from FaceBakery");
            }
            c.hits++;
            return new BakedQuad(vertices, face.tintIndex(), facing, sprite, shade);
        }
        c.missed++;
        var quad = baker.bakeQuad(from, to, face, sprite, side, state, rot, shade);
        if (s.count < LIMIT && quad.getClass() == BakedQuad.class && quad.getVertices().length == 32
                && quad.hasAmbientOcclusion() && quad.getSprite() == sprite && quad.isShade() == shade
                && quad.getTintIndex() == face.tintIndex()) {
            int p = s.count * WORDS;
            if (p == s.data.length) {
                int next = Math.min(LIMIT, s.count + 32768);
                s.data = Arrays.copyOf(s.data, next * WORDS);
            }
            System.arraycopy(c.key, 0, s.data, p, KEY);
            s.data[p + KEY] = quad.getDirection().ordinal();
            System.arraycopy(quad.getVertices(), 0, s.data, p + KEY + 1, 32);
            s.table[slot] = ++s.count;
        }
        return quad;
    }

    private boolean encode(Vector3f a, Vector3f b, BlockElementFace face, TextureAtlasSprite sprite,
            Direction side, ModelState model, BlockElementRotation rot, boolean shade) {
        if (sprite.getClass() != TextureAtlasSprite.class || face.faceData() != ExtraFaceData.DEFAULT
                || (model.getClass() != Variant.class && model.getClass() != BlockModelRotation.class)
                || model.mayApplyArbitraryRotation()) return false;
        Integer rotation = rotations.get(model.getRotation());
        var uv = face.uv();
        if (rotation == null || uv.getClass() != BlockFaceUV.class || uv.uvs == null || uv.uvs.length != 4)
            return false;
        vector(0, a);
        vector(3, b);
        for (int i = 0; i < 4; i++) geometry[6 + i] = uv.uvs[i];
        key[10] = uv.rotation;
        geometry[11] = sprite.getU0();
        geometry[12] = sprite.getU1();
        geometry[13] = sprite.getV0();
        geometry[14] = sprite.getV1();
        geometry[15] = sprite.uvShrinkRatio();
        key[16] = side.ordinal();
        key[17] = rotation;
        key[18] = (model.isUvLocked() ? 1 : 0) | (shade ? 2 : 0);
        key[19] = face.tintIndex();
        if (rot == null) {
            key[20] = 0;
            geometry[21] = geometry[22] = geometry[23] = geometry[24] = 0f;
        } else {
            key[20] = 1 + rot.axis().ordinal() + (rot.rescale() ? 3 : 0);
            geometry[21] = rot.angle();
            vector(22, rot.origin());
        }
        return true;
    }

    private void vector(int offset, Vector3f v) {
        geometry[offset] = v.x;
        geometry[offset + 1] = v.y;
        geometry[offset + 2] = v.z;
    }

    static final class Store {
        final int[] table = new int[LIMIT * 2];
        int[] data = new int[4096 * WORDS];
        int count;

        int slot(int[] k) {
            int h = Arrays.hashCode(k);
            int i = (h ^ (h >>> 16)) & (table.length - 1);
            while (table[i] != 0) {
                int p = (table[i] - 1) * WORDS;
                if (Arrays.equals(k, 0, KEY, data, p, p + KEY)) break;
                i = (i + 1) & (table.length - 1);
            }
            return i;
        }

        static Store read() {
            try {
                if (!Files.isRegularFile(FILE) || Files.size(FILE) > 68 + LIMIT * WORDS * 4) return new Store();
                byte[] bytes = Files.readAllBytes(FILE);
                if (bytes.length <= 68 || (bytes.length - 68) % (4 * WORDS) != 0) return new Store();
                ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < 64; i++) if (b.get() != QuadVersion.ID.charAt(i)) return new Store();
                CRC32 crc = new CRC32();
                crc.update(bytes, 68, bytes.length - 68);
                if (b.getInt() != (int)crc.getValue()) return new Store();
                Store s = new Store();
                s.count = b.remaining() / (4 * WORDS);
                if (s.count > LIMIT) return new Store();
                s.data = new int[s.count * WORDS];
                b.asIntBuffer().get(s.data);
                int[] k = new int[KEY];
                for (int i = 0; i < s.count; i++) {
                    int p = i * WORDS;
                    if (s.data[p + KEY] < 0 || s.data[p + KEY] >= 6) return new Store();
                    System.arraycopy(s.data, p, k, 0, KEY);
                    int slot = s.slot(k);
                    if (s.table[slot] != 0) return new Store();
                    s.table[slot] = i + 1;
                }
                return s;
            } catch (Exception ignored) {
                return new Store();
            }
        }

        void write() {
            try {
                Files.createDirectories(FILE.getParent());
                ByteBuffer b = ByteBuffer.allocate(68 + count * WORDS * 4).order(ByteOrder.LITTLE_ENDIAN);
                b.put(QuadVersion.ID.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                b.position(68);
                b.asIntBuffer().put(data, 0, count * WORDS);
                CRC32 crc = new CRC32();
                crc.update(b.array(), 68, b.capacity() - 68);
                b.putInt(64, (int)crc.getValue());
                Path tmp = FILE.resolveSibling("homelab-quad-v1.tmp");
                Files.write(tmp, b.array());
                Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                System.err.println("[HOMELAB] saved quads=" + count + " bytes=" + b.capacity());
            } catch (Exception e) {
                System.err.println("[HOMELAB] quad cache write unavailable: " + e.getClass().getSimpleName());
            }
        }
    }
}
