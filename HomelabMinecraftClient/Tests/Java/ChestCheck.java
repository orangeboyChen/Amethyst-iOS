import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.nowcent.homelab.minecraftclient.performance.ChestGeometry;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import org.joml.Vector3f;

public final class ChestCheck implements VertexConsumer {
    private final ByteBuffer data = ByteBuffer.allocate(72 * 36).order(ByteOrder.nativeOrder());

    public VertexConsumer addVertex(float x, float y, float z) { throw new AssertionError(); }
    public VertexConsumer setColor(int r, int g, int b, int a) { throw new AssertionError(); }
    public VertexConsumer setUv(float u, float v) { throw new AssertionError(); }
    public VertexConsumer setUv1(int x, int y) { throw new AssertionError(); }
    public VertexConsumer setUv2(int x, int y) { throw new AssertionError(); }
    public VertexConsumer setNormal(float x, float y, float z) { throw new AssertionError(); }

    @Override public void addVertex(float x, float y, float z, int color, float u, float v,
                                    int overlay, int light, float nx, float ny, float nz) {
        data.putFloat(x).putFloat(y).putFloat(z).putInt(color).putFloat(u).putFloat(v);
        data.putInt(overlay).putInt(light).put((byte)(nx*127)).put((byte)(ny*127)).put((byte)(nz*127)).put((byte)0);
    }

    static ByteBuffer render(ModelPart root, PoseStack stack, int light, int overlay) {
        var out = new ChestCheck();
        for (String name : new String[]{"lid", "lock", "bottom"}) {
            ModelPart part = root.getChild(name);
            if (!ChestGeometry.closed(part)) throw new AssertionError("not closed " + name);
            part.render(stack, out, light, overlay);
        }
        return out.data.flip();
    }

    private static void check(ModelPart root) {
        var data = render(root, new PoseStack(), 0, 0);
        var packed = ChestGeometry.capture(root.getChild("lid"),root.getChild("lock"),root.getChild("bottom"));
        if (!java.util.Arrays.equals(packed, ChestGeometry.unpack(data))) throw new AssertionError("capture mismatch");
        if (packed == null || packed.length != 72 * 9) throw new AssertionError("unexpected mesh");
        for (int angle = 0; angle > -360; angle -= 90) {
            PoseStack stack = new PoseStack();
            stack.translate(2.5f, 1.5f, -3.5f);
            stack.mulPose(Axis.YP.rotationDegrees(angle));
            stack.translate(-0.5f, -0.5f, -0.5f);
            int light = 0x00c00010 + (-angle * 16), overlay = 0x000a0000;
            var actual = render(root, stack, light, overlay);
            for (int i = 0; i < packed.length; i += 9) {
                Vector3f p = stack.last().pose().transformPosition(Float.intBitsToFloat(packed[i]),
                    Float.intBitsToFloat(packed[i+1]), Float.intBitsToFloat(packed[i+2]), new Vector3f());
                if (p.distance(actual.getFloat(), actual.getFloat(), actual.getFloat()) > 1e-5f)
                    throw new AssertionError("transformed position " + i);
                if (actual.getInt() != packed[i+3] || actual.getInt() != packed[i+4] ||
                    actual.getInt() != packed[i+5] || actual.getInt() != overlay || actual.getInt() != light)
                    throw new AssertionError("UV, light or color " + i);
                int n = packed[i+8];
                Vector3f normal = stack.last().normal().transform(new Vector3f((byte)n / 127f,
                    (byte)(n >> 8) / 127f, (byte)(n >> 16) / 127f));
                if (actual.get() != (byte)(normal.x*127) || actual.get() != (byte)(normal.y*127)
                        || actual.get() != (byte)(normal.z*127)) throw new AssertionError("normal " + i);
                actual.get();
            }
        }
        var lid = root.getChild("lid");
        var snapshot = new ChestGeometry.Part(lid, null);
        lid.xRot = -0.001f;
        if (ChestGeometry.closed(lid)) throw new AssertionError("open");
        lid.xRot = -0.0f;
        if (!ChestGeometry.closed(lid)) throw new AssertionError("reclosed");
        lid.x++;
        if (snapshot.matches(lid, null)) throw new AssertionError("translated");
        lid.visible = false;
        if (ChestGeometry.closed(lid)) throw new AssertionError("hidden");
        lid.visible = true;
        lid.xScale = 2;
        if (ChestGeometry.closed(lid)) throw new AssertionError("scaled");
        data.putInt(28, 0x00f000f0);
        if (ChestGeometry.unpack(data) != null) throw new AssertionError("emissive");
        data.putInt(28, 0);
        if (ChestGeometry.unpack(data.limit(data.limit()-1)) != null) throw new AssertionError("truncated");
    }

    public static void main(String[] args) {
        check(ChestRenderer.createSingleBodyLayer().bakeRoot());
        check(ChestRenderer.createDoubleBodyLeftLayer().bakeRoot());
        check(ChestRenderer.createDoubleBodyRightLayer().bakeRoot());
        System.out.println("PASS: three baked chest meshes x four directions, live light and animation fallback");
    }
}
