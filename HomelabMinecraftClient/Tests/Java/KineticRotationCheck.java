import com.nowcent.homelab.minecraftclient.performance.KineticRotation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

public final class KineticRotationCheck {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        KineticRotation cache = new KineticRotation();
        Matrix4f model = new Matrix4f();
        Matrix3f normal = new Matrix3f();
        for (int i = 0; i < 4096; i++) {
            float angle = (i - 2048) * .003f;
            int direction = i % 6;
            int slot = cache.lookup(model.identity(), normal.identity(), angle, direction);
            require(slot >= 0);
            model.translate(.5f, .5f, .5f).rotateZ(angle).translate(-.5f, -.5f, -.5f);
            normal.rotateZ(angle);
            Matrix4f expected = new Matrix4f(model);
            Matrix3f lighting = new Matrix3f(normal);
            cache.store(slot, model, normal, angle, direction);
            require(cache.lookup(model.identity(), normal.identity(), angle, (direction + 1) % 6) >= 0);
            require(cache.lookup(model, normal, Math.nextUp(angle), direction) >= 0);
            require(cache.lookup(model, normal, angle, direction) == KineticRotation.HIT);
            require(expected.equals(model) && lighting.equals(normal) && model.properties() == expected.properties());
        }
        require(cache.lookup(model.identity().translate(1, 0, 0), normal.identity(), 1, 1) == KineticRotation.BYPASS);
        require(cache.lookup(model.identity(), normal.scale(-1f), 1, 1) == KineticRotation.BYPASS);
        require(cache.lookup(model, normal.identity(), Float.NaN, 1) == KineticRotation.BYPASS);
        System.out.println("PASS kinetic pose reuse, collisions, direction, nonidentity and invalid inputs");
    }
}
