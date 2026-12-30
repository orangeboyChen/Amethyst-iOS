import java.util.Random;

class MotionCheck {
    private static double delta(double diff) {
        double d = diff % 360.0;
        if (d >= 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

    public static void main(String[] args) {
        System.load(args[0]);
        Random rng = new Random(63);
        double[] rotations = {-540, -359, -180, -179, 0, 179, 180, 359, 540};
        for (int i = 0; i < 50000; ++i) {
            double[] p = new double[12];
            for (int j = 0; j < 12; ++j) p[j] = rng.nextDouble() * 1440 - 720;
            if (i < 81) {
                p[3] = p[5] = rotations[i / 9];
                p[9] = p[11] = rotations[i % 9];
            }
            int steps = i % 6, headSteps = (i / 6) % 6;
            double[] expected = p.clone();
            for (int j = 0; j < 6; ++j) {
                int n = j == 5 ? headSteps : steps;
                if (n == 0) continue;
                double diff = p[j + 6] - p[j];
                expected[j] += (1.0 / n) * ((j == 3 || j == 5) ? delta(diff) : diff);
            }
            if (!RemoteMotion.step(p, steps, headSteps) || !java.util.Arrays.equals(expected, p))
                throw new AssertionError("Motion mismatch " + i);
        }
        if (RemoteMotion.step(new double[11], 1, 1) || RemoteMotion.step(new double[12], -1, 1))
            throw new AssertionError("Invalid input");
        System.out.println("PASS 50000 native poses, independent head motion, wrap and bounds");
    }
}
