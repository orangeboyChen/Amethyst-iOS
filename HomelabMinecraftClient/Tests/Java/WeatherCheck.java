import com.nowcent.homelab.minecraftclient.performance.WeatherNoise;
import net.minecraft.util.RandomSource;

public final class WeatherCheck {
    public static void main(String[] args) {
        var noise = new WeatherNoise();
        for (int i = -32768; i < 32768; i++) {
            long seed = i * 3121 + i * i * 45238971;
            for (int j = 0; j < 3; j++) {
                var expected = RandomSource.create(seed);
                if (noise.forSeed(seed).nextFloat() != expected.nextFloat())
                    throw new AssertionError("Rain at seed " + seed);
                expected.setSeed(seed);
                var actual = noise.forSeed(seed);
                for (int k = 0; k < 2; k++) {
                    if (actual.nextDouble() != expected.nextDouble()
                            || actual.nextGaussian() != expected.nextGaussian())
                        throw new AssertionError("Snow at seed " + seed);
                }
                // Adding the multiplier's inverse increments the hash by one
                // without changing the bucket for these inputs.
                if (j == 1) noise.forSeed(seed + 0xf1de83e19937733dL);
            }
        }
        System.out.println("PASS: 196608 rain and snow sequences");
    }
}
