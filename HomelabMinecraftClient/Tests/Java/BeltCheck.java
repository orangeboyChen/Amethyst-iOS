import com.nowcent.homelab.minecraftclient.performance.BeltScroll;
import com.nowcent.homelab.minecraftclient.performance.StaticSpriteMesh;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import net.createmod.catnip.render.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

final class BeltCheck {
    private static final class Stitched extends StitchedSprite {
        Stitched() { super(null, null); }
        void load(TextureAtlasSprite next) { sprite = next; }
    }

    private static void set(SpriteShiftEntry entry, String key, Stitched sprite) throws Exception {
        Field field = SpriteShiftEntry.class.getDeclaredField(key);
        field.setAccessible(true);
        field.set(entry, sprite);
    }

    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        var random = new Random(301);
        var from = new Stitched();
        var to = new Stitched();
        var entry = new SpriteShiftEntry();
        set(entry, "original", from);
        set(entry, "target", to);
        var data = new int[128*9];
        var mesh = new ShadeSeparatingSuperByteBuffer(new TemplateMesh(data));
        var field = mesh.getClass().getDeclaredField("spriteShiftFunc");
        field.setAccessible(true);
        var expected = new SuperByteBuffer.ShiftOutput();
        var fallback = new SuperByteBuffer.ShiftOutput();
        var output = ByteBuffer.allocateDirect(36*128).order(ByteOrder.nativeOrder());
        float[] scroll = new float[6];
        int tests = 0;
        for (int frame=0; frame<128; frame++) {
            float u = (frame & 1) == 0 ? 0 : random.nextFloat() - .5f;
            float v = (frame-64) / 127f;
            if ((frame & 1) == 0) mesh.shiftUVScrolling(entry, v);
            else mesh.shiftUVScrolling(entry, u, v);
            var original = (SuperByteBuffer.SpriteShiftFunc)field.get(mesh);
            var wrapper = new BeltScroll(original, entry, u, v);
            field.set(mesh, wrapper);
            // Simulate restitching after the shift was requested.
            from.load(new TextureAtlasSprite(random.nextFloat(), random.nextFloat()));
            to.load(new TextureAtlasSprite(random.nextFloat(), random.nextFloat()));
            if (!wrapper.pack(scroll)) throw new AssertionError("missing shift");
            int swaps = frame == 127 ? 128 : frame % 5;
            float[] state = new float[37+swaps+6];
            state[0] = state[5] = state[10] = state[15] = state[16] = state[20] = state[24] = 1;
            state[36] = swaps;
            for (int i=0; i<swaps; i++) state[37+i] = i;
            System.arraycopy(scroll, 0, state, 37+swaps, 6);
            for (int i=0; i<data.length; i+=9) {
                data[i+4] = Float.floatToRawIntBits(random.nextFloat());
                data[i+5] = Float.floatToRawIntBits(random.nextFloat());
            }
            for (int stride : new int[]{32,36}) {
                int[] job = {0,0,128,0,0,-1,-1,stride | 64};
                if (!MeshBatch.geometry(job,1,state,state.length,data,data.length,output))
                    throw new AssertionError("scroll rejected");
                for (int i=0; i<128; i++) {
                    float x = Float.intBitsToFloat(data[9*i+4]), y = Float.intBitsToFloat(data[9*i+5]);
                    original.shift(x, y, expected);
                    wrapper.shift(x, y, fallback);
                    if (output.getInt(i*stride+16) != Float.floatToRawIntBits(expected.u)
                        || output.getInt(i*stride+20) != Float.floatToRawIntBits(expected.v)
                        || expected.u != fallback.u || expected.v != fallback.v)
                        throw new AssertionError("UV mismatch at " + frame + "/" + i);
                    tests++;
                }
                if (MeshBatch.geometry(job,1,state,state.length-1,data,data.length,output))
                    throw new AssertionError("accepted incomplete scroll");
            }
            to.load(new TextureAtlasSprite(0,0) {});
            if (wrapper.pack(scroll)) throw new AssertionError("custom sprite");
            mesh.shiftUV(entry);
            if (field.get(mesh) instanceof BeltScroll) throw new AssertionError("stale shift");
            field.set(mesh, wrapper);
            mesh.reset();
            if (field.get(mesh) != null) throw new AssertionError("stale reset");
        }
        var cache = new StaticSpriteMesh();
        int[] originalData = data.clone(), last = null;
        for (int frame=0; frame<128; ++frame) {
            if (frame % 4 == 0) from.load(new TextureAtlasSprite(random.nextFloat(), random.nextFloat()));
            if (frame % 4 == 2 || frame == 0) to.load(new TextureAtlasSprite(random.nextFloat(), random.nextFloat()));
            mesh.shiftUV(entry);
            var shift = (SuperByteBuffer.SpriteShiftFunc)field.get(mesh);
            cache.capture(entry, shift);
            int[] copy = cache.resolve(data, shift);
            if (copy == null || (copy == last) != (frame % 2 == 1)) throw new AssertionError("atlas invalidation");
            last = copy;
            for (int i=0; i<data.length; i+=9) {
                shift.shift(Float.intBitsToFloat(data[i+4]), Float.intBitsToFloat(data[i+5]), expected);
                for (int j=0; j<9; j++) {
                    int bits = j == 4 ? Float.floatToRawIntBits(expected.u)
                        : j == 5 ? Float.floatToRawIntBits(expected.v) : originalData[i+j];
                    if (copy[i+j] != bits || data[i+j] != originalData[i+j]) throw new AssertionError("static UV");
                }
            }
            cache.capture(entry, shift);
            mesh.shiftUVScrolling(entry, .25f);
            if (cache.resolve(data, (SuperByteBuffer.SpriteShiftFunc)field.get(mesh)) != null)
                throw new AssertionError("overwritten shift");
            mesh.reset();
        }
        System.out.println("PASS 16384 fixed-shift vertices, atlas replacement and scrolling fallback");
        System.out.println("PASS " + tests + " Catnip scrolling vertices in BLOCK and NEW_ENTITY");
    }
}
