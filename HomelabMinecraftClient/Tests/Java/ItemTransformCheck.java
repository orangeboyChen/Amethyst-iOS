import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.ItemTransformPlan;
import java.util.Random;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ItemTransformCheck {
    private static Vector3f angles(Random r) {
        return new Vector3f(r.nextFloat(-360,360),r.nextFloat(-360,360),r.nextFloat(-360,360));
    }

    public static void main(String[] args) {
        Random r = new Random(56);
        var expected = new PoseStack();
        var actual = new PoseStack();
        var a = new float[25];
        var b = new float[25];
        for (int i = 0; i < 10000; i++) {
            var t = new ItemTransform(i%2==0 ? new Vector3f() : angles(r), new Vector3f(),
                new Vector3f(1), i%3==0 ? new Vector3f() : angles(r));
            boolean left = (i & 8) != 0;
            var plan = new ItemTransformPlan(t,left);
            if (plan.matches(t,!left)) throw new AssertionError("opposite hand");
            for (int j = 0; j < 3; j++) {
                t.translation.set(angles(r)).mul(.01F);
                t.scale.set(j==0 ? new Vector3f(.25F) : j==1 ? new Vector3f(-1,1,1) : new Vector3f(1,2,-3));
                if (!plan.matches(t,left)) throw new AssertionError("pose should remain live");
                var spin = new Quaternionf().rotationY(r.nextFloat() * 6.28F);
                expected.pushPose();
                actual.pushPose();
                expected.mulPose(spin);
                actual.mulPose(spin);
                t.apply(left,expected);
                plan.apply(t,actual);
                expected.last().pose().get(a,0);
                expected.last().normal().get(a,16);
                actual.last().pose().get(b,0);
                actual.last().normal().get(b,16);
                if (expected.last().pose().properties() != actual.last().pose().properties())
                    throw new AssertionError("matrix properties");
                for (int k=0;k<a.length;k++) {
                    if (Float.floatToRawIntBits(a[k]) != Float.floatToRawIntBits(b[k]))
                        throw new AssertionError("matrix mismatch " + i + "/" + j + "/" + k);
                }
                actual.popPose();
                expected.popPose();
            }
            var v = i%5 == 0 ? t.rotation : t.rightRotation;
            v.x = v.x == 0 ? -0F : -v.x;
            if (plan.matches(t,left)) throw new AssertionError("stale rotation");
        }
        System.out.println("PASS 30000 live item poses, both hands, two rotations, mirrored and non-uniform scales");
    }
}
