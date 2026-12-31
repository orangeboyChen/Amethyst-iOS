import java.util.Random;
import java.util.Arrays;

public final class BiomeColorsCheck {
    static final double[] kernel = {0,1,4,6,4,1,0};
    static double weight(int i, double p) {
        return kernel[i+1] + p*(kernel[i] - kernel[i+1]);
    }
    public static void main(String[] args) {
        System.load(args[0]);
        Random random = new Random(211);
        byte[] map = new byte[216];
        double[] rgb = new double[648], out = new double[3];
        for (int k=0; k<10000; k++) {
            int size = 1 + k%216;
            for (int i=0; i<216; i++) map[i] = (byte)(size == 216 ? i : random.nextInt(size));
            for (int i=0; i<3*size; i++) rgb[i] = random.nextDouble();
            double x = k%2 == 0 ? 0 : random.nextDouble();
            double y = k%3 == 0 ? 1 : random.nextDouble();
            double z = random.nextDouble();
            double[] expected = new double[3];
            double total = 0;
            for (int i=0; i<216; i++) {
                double w = weight(i/36,x) * weight((i/6)%6,y) * weight(i%6,z);
                total += w;
                for (int j=0; j<3; j++) expected[j] += w*rgb[3*(map[i]&255)+j];
            }
            for (int j=0; j<3; j++) expected[j] *= 1/total;
            if (!BiomeCorner.sample(x,y,z,map,rgb,size,out) || !Arrays.equals(out, expected))
                throw new AssertionError("RGB mismatch " + k);
        }
        Arrays.fill(out,-1);
        map[215] = -1;
        if (BiomeCorner.sample(0,0,0,map,rgb,216,out)
                || BiomeCorner.sample(0,0,0,new byte[215],rgb,1,out)
                || BiomeCorner.sample(0,0,0,new byte[216],new double[2],1,out)
                || BiomeCorner.sample(Double.NaN,0,0,new byte[216],rgb,1,out)
                || !Arrays.equals(out, new double[]{-1,-1,-1})) throw new AssertionError("Invalid spans");
        System.out.println("PASS 10000 exact 6x6x6 sky/fog samples, unsigned palette IDs and invalid ranges");
    }
}
