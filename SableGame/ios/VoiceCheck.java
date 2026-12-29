import de.maxhenkel.voicechat.concentus.OpusDecoder;
import de.maxhenkel.voicechat.plugins.impl.opus.JavaOpusEncoderImpl;
import de.maxhenkel.opus4j.OpusEncoder.Application;
import java.nio.file.Files;
import java.nio.file.Path;

public class VoiceCheck {
    public static void check() throws Exception {
        var encoder = new JavaOpusEncoderImpl(48000, 960, 1275, Application.VOIP);
        var decoder = new OpusDecoder(48000, 1);
        try {
            int bytes = 0;
            for (int i = 0; i < 10; i++) {
                byte[] packet = encoder.encode(new short[960]);
                if (packet.length == 0 || decoder.decode(packet, 0, packet.length, new short[960], 0, 960, false) != 960) {
                    throw new IllegalStateException("Unexpected Opus frame length");
                }
                bytes += packet.length;
            }
            String result = "Simple Voice Chat: 10 silent frames, 48000 Hz mono, 960 samples each, " + bytes + " bytes encoded";
            Files.writeString(Path.of("voice-result.txt"), result);
            System.err.println(result);
        } finally {
            encoder.close();
        }
    }
}
