import java.util.Random;

public final class VectorRootsCheck {
    private static void check(double d) {
        double expected = Math.sqrt(d);
        if (Double.doubleToLongBits(expected) != Double.doubleToLongBits(org.joml.Math.sqrt(d)) ||
            Double.doubleToLongBits(1/expected) != Double.doubleToLongBits(org.joml.Math.invsqrt(d)))
            throw new AssertionError("double " + d);
        float x = (float)d;
        float root = (float)Math.sqrt(x);
        if (Float.floatToIntBits(root) != Float.floatToIntBits(org.joml.Math.sqrt(x)) ||
            Float.floatToIntBits(1f/root) != Float.floatToIntBits(org.joml.Math.invsqrt(x)))
            throw new AssertionError("float " + x);
    }

    public static void main(String[] args) {
        if (args.length > 0) System.load(args[0]);
        for (double v : new double[]{0d,-0d, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY,
                Double.NaN, Double.MIN_NORMAL, Math.nextDown(Double.MIN_NORMAL), Double.MIN_VALUE,
                Double.MAX_VALUE, Float.MIN_VALUE, Float.MIN_NORMAL, Float.MAX_VALUE, -1d}) check(v);
        var random = new Random(635);
        for (int i=0; i<100000; ++i) {
            check(Double.longBitsToDouble(random.nextLong()));
            check(Float.intBitsToFloat(random.nextInt()));
            check(random.nextDouble());
        }
        System.out.println("PASS 300,000 inputs, both precisions, square root and inverse square root");
    }
}
