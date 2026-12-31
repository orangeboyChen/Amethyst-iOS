import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

public class RuntimeCheck {
    // Resolve the provider from the installed pack without assuming its vendor namespace.
    static void checkPhysics(Path mods) throws Exception {
        try (var files = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path path : files) {
                try (var jar = new JarFile(path.toFile())) {
                    var provider = jar.stream().map(e -> e.getName())
                        .filter(n -> n.endsWith("/api/physics/PhysicsPipelineProvider.class"))
                        .findFirst();
                    if (provider.isEmpty()) continue;
                    String entry = provider.get();
                    String name = entry.substring(0, entry.length() - ".class".length()).replace('/', '.');
                    try (var loader = new URLClassLoader(new URL[]{path.toUri().toURL()}, RuntimeCheck.class.getClassLoader())) {
                        Class.forName(name, false, loader);
                    }
                    return;
                }
            }
        }
        throw new ClassNotFoundException("PhysicsPipelineProvider");
    }

    public static void main(String[] args) throws Exception {
        String vm = System.getProperty("java.vm.name");
        if (!vm.contains("Zero")) throw new IllegalStateException(vm);
        System.out.println(vm + " " + Runtime.version().feature());
        Class.forName("cpw.mods.bootstraplauncher.BootstrapLauncher", false, RuntimeCheck.class.getClassLoader());
        checkPhysics(Path.of(System.getProperty("homelab.mods")));
        System.out.println("No-JIT probe OK");
    }
}
