import com.nowcent.homelab.minecraftclient.performance.WheelMountBoxes;
import java.util.Arrays;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Confirm the precise pinned bytecode sites, then compare both sets of
// local boxes through the packaged AABB.clip with the same rays.
public final class WheelMountCheck {
    private static void target(String type, String method, String receiver, String name, String desc) throws Exception {
        var node = new ClassNode();
        new ClassReader(type).accept(node, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        int found = 0;
        for (var m: node.methods) if (m.name.equals(method)) {
            for (var insn: m.instructions) if (insn instanceof MethodInsnNode call
                    && call.owner.equals(receiver) && call.name.equals(name) && call.desc.equals(desc)) found++;
        }
        if (found != 1) throw new AssertionError(type + "." + method + " calls " + found);
    }

    private static void compare(VoxelShape shape, Vec3 from, Vec3 to, BlockPos at) {
        var expected = AABB.clip(shape.toAabbs(),from,to,at);
        var result = AABB.clip(WheelMountBoxes.boxes(shape),from,to,at);
        if (expected == null || result == null) {
            if (expected != result) throw new AssertionError("different hit");
            return;
        }
        if (!expected.getLocation().equals(result.getLocation()) || expected.getDirection()!=result.getDirection()
                || !expected.getBlockPos().equals(result.getBlockPos()) || expected.isInside()!=result.isInside())
            throw new AssertionError("hit result");
        Vec3 p = result.getLocation();
        double dx = p.x-from.x, dy=p.y-from.y, dz=p.z-from.z;
        if (Double.doubleToLongBits(org.joml.Math.sqrt(dx*dx+dy*dy+dz*dz))
                != Double.doubleToLongBits(from.distanceTo(p))) throw new AssertionError("distance");
    }

    private static long measure(boolean cached) {
        VoxelShape block = Shapes.block();
        Vec3 a = new Vec3(.5,2.5,.5), b = new Vec3(.5,-2.5,.5);
        long start = System.nanoTime();
        for (int i=0; i<1024; i++) {
            if (AABB.clip(cached ? WheelMountBoxes.boxes(block) : block.toAabbs(), a, b, BlockPos.ZERO) == null)
                throw new AssertionError("miss");
        }
        return System.nanoTime()-start;
    }

    public static void main(String[] args) throws Exception {
        String phys = "net/minecraft/world/phys/";
        String voxel = phys + "shapes/VoxelShape";
        target(voxel, "clip", voxel, "toAabbs", "()Ljava/util/List;");
        target(phys+"Vec3", "distanceTo", "java/lang/Math", "sqrt", "(D)D");
        var full = Shapes.block();
        var slab = Shapes.box(0,0,0,1,.5,1);
        var stairs = Shapes.or(slab, Shapes.box(.5,.5,0,1,1,1));
        var boxes = WheelMountBoxes.boxes(full);
        if (boxes != WheelMountBoxes.boxes(full) || !boxes.equals(full.toAabbs())
                || WheelMountBoxes.boxes(slab) == WheelMountBoxes.boxes(slab))
            throw new AssertionError("identity");
        try { boxes.clear(); throw new AssertionError("mutable"); }
        catch (UnsupportedOperationException expected) {}
        var random = new Random(20261230);
        int rays = 0;
        for (var shape : new VoxelShape[]{full,slab,stairs,Shapes.empty()}) {
            for (int i=0; i<1024; i++) {
                var at = new BlockPos(random.nextInt(50000000)-25000000,random.nextInt(400)-64,i-512);
                double x = i%4==0 ? 0 : i%4==1 ? 1 : random.nextDouble();
                Vec3 from = new Vec3(at.getX()+x, at.getY()+2.5,at.getZ()+.5);
                compare(shape,from,from.add(0,-5,0),at);
                compare(shape,from,from.add(random.nextDouble()-.5,-5,random.nextDouble()-.5),at);
                rays+=2;
            }
        }
        System.out.println("PASS "+rays+" vertical and tilted casts, edge hits, distances and non-full fallbacks");
        var original = new long[9];
        var cached = new long[9];
        for (int i=0; i<9; ++i) {
            if (i%2==0) original[i]=measure(false);
            cached[i]=measure(true);
            if (i%2!=0) original[i]=measure(false);
        }
        Arrays.sort(original);
        Arrays.sort(cached);
        System.out.println("1024 full-block decompositions + clips, median original "+original[4]/1000
            +" us, shared "+cached[4]/1000+" us");
    }
}
