import com.nowcent.homelab.minecraftclient.performance.PaintingTiles;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

public final class PaintingCheck {
    private static void layout() throws Exception {
        var renderer = new ClassNode();
        new ClassReader("net/minecraft/client/renderer/entity/PaintingRenderer").accept(renderer, 0);
        int normals = 0, vertices = 0, lights = 0;
        for (var method : renderer.methods) {
            for (var insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode call)) continue;
                if (method.name.equals("renderPainting")) {
                    if (call.name.equals("getLightColor")) lights++;
                    if (call.name.equals("vertex") && call.owner.equals(renderer.name)
                            && call.desc.endsWith("FFFFFIIII)V")) vertices++;
                }
                if (method.name.equals("vertex") && call.name.equals("setNormal")) normals++;
            }
        }
        if (vertices != 24 || lights != 1 || normals != 1) throw new AssertionError("renderer changed");
        int count = 6 * 24 * 9;
        var bytes = ByteBuffer.allocateDirect(8 + 4 * count).order(ByteOrder.nativeOrder());
        bytes.position(8);
        for (int i = 0; i < count; i++) bytes.putInt(i * 0x71a35);
        bytes.flip().position(8);
        var result = PaintingTiles.capture(2, 3, bytes);
        if (bytes.position() != 8 || result.vertices().length != 6) throw new AssertionError();
        for (int i = 0; i < count; i++)
            if (result.vertices()[i / 216][i % 216] != i * 0x71a35) throw new AssertionError("word " + i);
        bytes.limit(bytes.limit() - 1);
        if (PaintingTiles.capture(2, 3, bytes) != null) throw new AssertionError("short mesh");
    }

    public static void main(String[] args) throws Exception {
        layout();
        var random = new Random(389);
        int checked = 0;
        for (var face : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            for (int w = 1; w <= 16; w++) for (int h = 1; h <= 16; h++) {
                var tiles = new PaintingTiles(w, h, new int[0][]);
                for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) {
                    double x = random.nextInt(400) - 200 + 0.5;
                    double y = random.nextInt(400) - 200 + random.nextDouble();
                    double z = random.nextInt(400) - 200 + 0.5;
                    var pos = tiles.lightPosition(i * h + j, face, x, y, z, Mth.floor(x), Mth.floor(z));
                    float left = -w / 2f + i, bottom = -h / 2f + j;
                    float dx = (left + (left + 1)) / 2, dy = (bottom + (bottom + 1)) / 2;
                    if (pos.getX() != Mth.floor(x - dx * face.getStepZ()) ||
                        pos.getY() != Mth.floor(y + dy) ||
                        pos.getZ() != Mth.floor(z + dx * face.getStepX()))
                        throw new AssertionError("light " + face + " " + w + "x" + h);
                    checked++;
                }
            }
        }
        System.out.println("PASS: renderer layout, packed tile data, " + checked + " light positions");
    }
}
