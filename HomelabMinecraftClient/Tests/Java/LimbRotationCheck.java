import com.nowcent.homelab.minecraftclient.performance.LimbRotation;
import java.util.Random;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

public class LimbRotationCheck {
    private static void compare(float[] expected, float[] actual) {
        for (int i = 0; i < actual.length; i++)
            if (expected[i] != actual[i])
                throw new AssertionError(i + " expected " + expected[i] + ", got " + actual[i]);
    }

    public static void main(String[] args) {
        Random random = new Random(31);
        float[] edges = {0f, -0f, 1.5707964f, -1.5707964f, 3.1415927f, -3.1415927f};
        for (int i = 0; i < 10000; i++) {
            Matrix4f pose = new Matrix4f();
            if (i%4 != 0) pose.translate(random.nextFloat(), -1.5f, 10f);
            if (i%4 >= 2) pose.rotateZYX(random.nextFloat(), random.nextFloat(), random.nextFloat());
            if (i%4 == 3) pose.scale(-1f, 2f, 3f);
            Matrix3f normal = pose.normal(new Matrix3f());
            float angle = i < edges.length ? edges[i] : random.nextFloat(-6.3f, 6.3f);
            Matrix4f expected = new Matrix4f(pose).rotateZYX(0f, 0f, angle);
            Matrix3f expectedNormal = new Matrix3f(normal).rotateZYX(0f, 0f, angle);
            if (!LimbRotation.apply(pose, normal, angle) || pose.properties() != expected.properties())
                throw new AssertionError("Unexpected flags at " + i);
            compare(expected.get(new float[16]), pose.get(new float[16]));
            compare(expectedNormal.get(new float[9]), normal.get(new float[9]));
        }
        if (LimbRotation.apply(new Matrix4f().perspective(1f, 1f, .1f, 10f), new Matrix3f(), .4f)
                || LimbRotation.apply(new Matrix4f(), new Matrix3f(), Float.NaN))
            throw new AssertionError("Unsupported input accepted");
        System.out.println("10,000 pure X rotations match JOML ZYX");
    }
}
