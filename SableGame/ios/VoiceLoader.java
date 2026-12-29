import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

public class VoiceLoader {
    public static void check(String dir) throws Exception {
        URL[] urls = {Path.of(dir, "voicecheck.jar").toUri().toURL(), Path.of(dir, "voice.jar").toUri().toURL()};
        try (var loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            loader.loadClass("VoiceCheck").getMethod("check").invoke(null);
        }
    }
}
