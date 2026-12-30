import cpw.mods.jarhandling.*;
import cpw.mods.niofs.union.*;
import java.nio.file.*;
import java.util.*;
public class PackageCheck {
    public static void main(String[] args) throws Exception {
        var ctor=Class.forName("cpw.mods.bootstraplauncher.BootstrapLauncher$PackageTracker").getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var pkgs=new HashSet<String>();
        long total=0;
        for (String lib:args) {
            Path p=Path.of(lib);
            Path[] paths={p};
            var filter=(UnionPathFilter)ctor.newInstance(Set.copyOf(pkgs),paths);
            try(var jar=new JarContentsBuilder().paths(paths).pathFilter(filter).build()) {
                long t=System.nanoTime();
                var packages=jar.getPackages();
                total+=System.nanoTime()-t;
                if (!packages.equals(jar.getPackagesExcluding()))
                    throw new AssertionError("Package mismatch for " + p.getFileName());
                pkgs.addAll(packages);
            }
        }
        System.err.printf("Time in package lookup %.1f ms (%d libs, %d packages)%n",total/1e6,args.length,pkgs.size());
    }
}
