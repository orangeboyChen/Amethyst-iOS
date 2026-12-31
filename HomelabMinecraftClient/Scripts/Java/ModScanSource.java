package cpw.mods.niofs.union;

import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Path;

// A primary path alone does not identify the bytes of a merged jar.
public final class ModScanSource {
    public static Path single(FileSystem view) {
        if (view.getClass() != UnionFileSystem.class) return null;
        var roots = ((UnionFileSystem)view).getBasePaths();
        if (roots.size() != 1) return null;
        Path file = roots.getFirst();
        return file.getFileSystem() == FileSystems.getDefault() ? file : null;
    }
}
