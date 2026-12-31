import java.util.Random;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

public final class AnimationLengthCheck {
    private static void site(String type, String method) throws Exception {
        var node = new ClassNode();
        new ClassReader(type).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        int sites = 0;
        for (var m : node.methods) if ((m.name + m.desc).equals(method))
            for (var insn : m.instructions)
                if (insn instanceof MethodInsnNode c && c.getOpcode() == Opcodes.INVOKESTATIC
                        && c.owner.equals("java/lang/Math") && c.name.equals("sqrt") && c.desc.equals("(D)D"))
                    sites++;
        if (sites != 1) throw new AssertionError(type + "." + method + " sites=" + sites);
    }

    private static void root(double sum) {
        if (Double.doubleToLongBits(Math.sqrt(sum)) != Double.doubleToLongBits(org.joml.Math.sqrt(sum)))
            throw new AssertionError("Root differs for " + Double.toHexString(sum));
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) System.load(args[0]);
        site("net.minecraft.util.Mth", "length(DD)D");
        site("net.minecraft.util.Mth", "length(DDD)D");
        site("net.minecraft.world.phys.Vec3", "length()D");
        site("net.minecraft.world.phys.Vec3", "horizontalDistance()D");
        for (double x : new double[]{0, -0.0, Double.MIN_VALUE, Double.MIN_NORMAL,
                Math.nextDown(Double.MIN_NORMAL), Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NaN})
            root(x);
        var random = new Random(33);
        for (int i = 0; i < 10000; i++) {
            double x = random.nextDouble(-8,8), y = random.nextDouble(-1,1);
            double z = Double.longBitsToDouble(random.nextLong());
            root(x*x + y*y);
            root(x*x + z*z);
            root(x*x + y*y + z*z);
        }
        System.out.println("PASS four length call sites and 30,000 squared lengths");
    }
}
