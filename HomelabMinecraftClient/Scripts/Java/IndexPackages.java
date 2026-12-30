import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Host only. Keep one real class entry per package because the pinned
// BootstrapLauncher filters classes by package. Do not change any JAR reader,
// verifier, service lookup, or content exclusion rules.
class IndexPackages {
    public static void main(String[] args) throws Exception {
        Path base=Path.of(args[0]), sjh=Path.of(args[1]), helper=Path.of(args[2]);
        String prefix="cpw/mods/jarhandling/impl/";
        var index=new TreeMap<String,Collection<String>>();
        try(var files=Files.walk(base)) {
            for(var path:files.filter(p->p.toString().endsWith(".jar") && !p.equals(sjh)).toList()) {
                var map=new TreeMap<String,String>();
                try(var zip=new ZipFile(path.toFile())) {
                    var it=zip.entries();
                    while(it.hasMoreElements()) {
                        var name=it.nextElement().getName();
                        int slash=name.lastIndexOf('/');
                        if(slash>0 && name.endsWith(".class") && !name.startsWith("META-INF/"))
                            map.putIfAbsent(name.substring(0,slash),name);
                    }
                }
                index.put(base.relativize(path)+"#"+Files.size(path),map.values());
            }
        }
        try(var file=FileSystems.newFileSystem(sjh)) {
            try(var entries=Files.list(file.getPath("/META-INF"))) {
                if(entries.anyMatch(p->p.toString().toUpperCase(Locale.ROOT).matches(".*[.](SF|RSA|DSA|EC)")))
                    throw new IOException("Cannot modify a signed archive");
            }
            var path=file.getPath("/cpw/mods/jarhandling/JarContentsBuilder.class");
            var node=new ClassNode();
            new ClassReader(Files.readAllBytes(path)).accept(node,0);
            int calls=0, allocs=0;
            for(var method:node.methods) if(method.name.equals("build"))
                for(var insn:method.instructions.toArray()) {
                    if(insn instanceof TypeInsnNode n && n.getOpcode()==Opcodes.NEW && n.desc.equals(prefix+"JarContentsImpl")) {
                        n.desc=prefix+"HomelabPackages";
                        allocs++;
                    }
                    if(insn instanceof MethodInsnNode m && m.owner.equals(prefix+"JarContentsImpl") && m.name.equals("<init>") &&
                        m.desc.equals("([Ljava/nio/file/Path;Ljava/util/function/Supplier;Lcpw/mods/niofs/union/UnionPathFilter;)V")) {
                        calls++;
                        var extra=new InsnList();
                        extra.add(new VarInsnNode(Opcodes.ALOAD,0));
                        extra.add(new FieldInsnNode(Opcodes.GETFIELD,node.name,"pathFilter","Lcpw/mods/niofs/union/UnionPathFilter;"));
                        method.instructions.insertBefore(m,extra);
                        m.owner=prefix+"HomelabPackages";
                        m.desc=m.desc.replace(")V","Lcpw/mods/niofs/union/UnionPathFilter;)V");
                    }
                }
            if(calls!=1 || allocs!=1) throw new IOException("Unexpected JarContentsBuilder class");
            var writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            Files.write(path,writer.toByteArray());
            Files.copy(helper.resolve(prefix+"HomelabPackages.class"),file.getPath("/"+prefix+"HomelabPackages.class"));
            try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file.getPath("/"+prefix+"homelab-packages.bin"))))) {
                out.writeInt(index.size());
                for(var e:index.entrySet()) {
                    out.writeUTF(e.getKey());
                    out.writeInt(e.getValue().size());
                    for(String name:e.getValue())out.writeUTF(name);
                }
            }
        }
    }
}
