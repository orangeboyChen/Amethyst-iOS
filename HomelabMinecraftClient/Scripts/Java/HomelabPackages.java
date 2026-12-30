package cpw.mods.jarhandling.impl;
import cpw.mods.niofs.union.UnionPathFilter;
import java.util.function.Supplier;
import java.util.jar.Manifest;
import java.io.*;
import java.nio.file.*;
import java.util.*;

// Only immutable libraries in the application bundle qualify. The original
// filter is wrapped by JarContentsBuilder, so use the original to identify the
// bootstrap scan and the wrapper to actually check each representative path.
public final class HomelabPackages extends JarContentsImpl {
    private final Path path;
    private final UnionPathFilter tracker;
    private volatile Set<String> packages;

    public HomelabPackages(Path[] paths, Supplier<Manifest> manifest, UnionPathFilter filter, UnionPathFilter original) {
        super(paths,manifest,filter);
        path=paths.length==1 ? paths[0] : null;
        tracker=original != null && original.getClass().getName().equals("cpw.mods.bootstraplauncher.BootstrapLauncher$PackageTracker") ? filter : null;
    }

    private static final Map<String,String[]> INDEX = readIndex();
    private static Map<String,String[]> readIndex() {
        var index = new HashMap<String,String[]>();
        try (var stream = HomelabPackages.class.getResourceAsStream("homelab-packages.bin")) {
            if (stream == null) return Map.of();
            var in = new DataInputStream(new BufferedInputStream(stream));
            int count = in.readInt();
            for (int i=0; i<count; i++) {
                String key = in.readUTF();
                String[] entries = new String[in.readInt()];
                for (int j=0; j<entries.length; j++) entries[j]=in.readUTF();
                index.put(key,entries);
            }
        } catch(IOException e) { return Map.of(); }
        return index;
    }

    @Override public Set<String> getPackages() {
        if (packages!=null) return packages;
        if (path!=null && tracker!=null) {
            Path p=path;
            String base = System.getProperty("libraryDirectory");
            if (base!=null && p.getFileSystem()==FileSystems.getDefault() && p.startsWith(base)) {
                try {
                    String key=Path.of(base).relativize(p).toString()+"#"+Files.size(p);
                    String[] entries=INDEX.get(key);
                    if (entries!=null) {
                        var result=new HashSet<String>();
                        for (String path:entries) {
                            String pkg=path.substring(0,path.lastIndexOf('/')).replace('/','.');
                            if (tracker.test(path,p)) result.add(pkg);
                        }
                        if (Boolean.getBoolean("homelab.tracePackages"))
                            System.err.println("Indexed: "+key+" "+result.size());
                        return packages = Set.copyOf(result);
                    }
                } catch(IOException ignoredFailure) { /* Fall through to the original walker. */ }
            }
        }
        return super.getPackages();
    }

}
