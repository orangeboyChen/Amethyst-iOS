import org.lwjgl.system.Library;
import java.nio.file.*;
public final class FrameworkCheck {
    public static void main(String[] args) throws Exception {
        var home = Path.of(System.getProperty("java.home"));
        System.out.println("Java home " + home);
        if (!Files.isRegularFile(home.resolve("lib/modules")) ||
            !Files.isRegularFile(home.resolve("lib/security/cacerts"))) {
            throw new AssertionError("Bad Java home");
        }
        java.time.ZoneId.of("Asia/Shanghai").getRules();
        try (var zip = FileSystems.newFileSystem(Path.of(System.getenv("BUNDLE_PATH"), "bridge.jar"))) {
            Files.getLastModifiedTime(zip.getPath("/MetalFrame.class"));
        }
        javax.net.ssl.SSLContext.getDefault().getSocketFactory();
        System.out.println("PASS time zone database, JAR timestamps and TLS initialization");
        Library.initialize();
        System.out.println("PASS LWJGL JNI");
        for (String s : new String[]{"lwjgl_stb", "lwjgl_opengl", "lwjgl_tinyfd", "lwjgl_nanovg", "lwjgl_vma"}) {
            Library.loadSystem("org.lwjgl", s);
            System.out.println("PASS " + s);
        }
        for (String name : new String[]{"openal", "freetype", "libtinygl4angle.dylib"}) {
            var lib = Library.loadNative("org.lwjgl", name);
            System.out.println("PASS " + name + " -> " + lib.getPath());
        }
        Class.forName("org.lwjgl.glfw.GLFW");
        System.out.println("PASS GLFW framework");
        new ConveyorCheck().check();
    }
}
