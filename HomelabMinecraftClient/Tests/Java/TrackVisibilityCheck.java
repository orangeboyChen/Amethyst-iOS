import com.nowcent.homelab.minecraftclient.performance.TrackVisibility;
import org.joml.Matrix4f;

class TrackVisibilityCheck {
    public static void main(String[] args) {
        Matrix4f m = new Matrix4f().translation(2, 4, -5);
        if (!TrackVisibility.cameraTranslation(m, 2, 4, -5)
                || TrackVisibility.cameraTranslation(m, 2, 3, -5)
                || TrackVisibility.cameraTranslation(m.rotateY(.5f), 2, 4, -5)) throw new AssertionError();
        Matrix4f p = new Matrix4f().perspective(1.2f, 2f, .05f, 192f);
        Matrix4f v = new Matrix4f();
        if (TrackVisibility.outside(p,v,-1,-1,-20,1,1,-18)
                || TrackVisibility.outside(p,v,-1,-1,-20,1,1,20)
                || !TrackVisibility.outside(p,v,-1,-1,18,1,1,20)
                || TrackVisibility.outside(p,v.rotateY((float)Math.PI),-1,-1,18,1,1,20))
            throw new AssertionError();
        System.out.println("PASS global track translation, transformed sublevels, crossing curves and camera turns");
    }
}
