import java.lang.reflect.Method;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.world.entity.Entity;

public class EntityLightCheck {
    public static void main(String[] args) throws Exception {
        Class<?>[] renderers = {CowRenderer.class, ChickenRenderer.class, PigRenderer.class,
                                SheepRenderer.class, ItemEntityRenderer.class};
        for (Class<?> renderer : renderers) {
            if (renderer.getMethod("getPackedLightCoords", Entity.class, float.class)
                        .getDeclaringClass() != EntityRenderer.class)
                throw new AssertionError("Custom probe in " + renderer);
            for (Class<?> c = renderer; c != EntityRenderer.class; c = c.getSuperclass()) {
                for (Method method : c.getDeclaredMethods()) {
                    if (method.getName().equals("getBlockLightLevel") || method.getName().equals("getSkyLightLevel"))
                        throw new AssertionError("Custom brightness in " + method);
                }
            }
        }
        System.out.println("PASS five stock renderers inherit both brightness getters");
    }
}
