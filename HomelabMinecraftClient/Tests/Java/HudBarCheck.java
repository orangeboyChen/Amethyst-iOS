import com.nowcent.homelab.minecraftclient.performance.HudBarState;
import java.lang.invoke.MethodHandles;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.*;

public final class HudBarCheck {
    private static final String GUI = "net/minecraft/client/gui/GuiGraphics";
    private static final String BUFFERS = "net/minecraft/client/renderer/MultiBufferSource$BufferSource";
    private static final String TYPE = "net/minecraft/client/renderer/RenderType";
    private static final String PERF = "com/nowcent/homelab/minecraftclient/performance/";

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    // Pin the exact sequence: no other callback or draw between the pair.
    static void targets() throws Exception {
        var gui = new ClassNode();
        new ClassReader(GUI).accept(gui, 0);
        var calls = new ArrayList<String>();
        for (var m : gui.methods) if (m.name.equals("renderItemDecorations") && m.desc.endsWith("Ljava/lang/String;)V"))
            for (var insn : m.instructions) if (insn instanceof MethodInsnNode c) calls.add(c.name);
        int start = calls.indexOf("fill");
        check(start > 0 && calls.subList(start-1, start+3).equals(List.of("guiOverlay","fill","guiOverlay","fill")));
        check(Collections.frequency(calls, "fill") == 3 && calls.indexOf("getCooldownPercent") > start+2
            && calls.lastIndexOf("fill") < calls.indexOf("popPose") && calls.getLast().equals("render"));
        var source = new ClassNode();
        new ClassReader(BUFFERS).accept(source, 0);
        calls.clear();
        for (var m : source.methods) if (m.name.equals("endBatch") && m.desc.equals("()V"))
            for (var insn : m.instructions) if (insn instanceof MethodInsnNode c) calls.add(c.name);
        check(calls.get(0).equals("endLastBatch") && calls.get(1).equals("keySet"));
    }

    // Load the compiled handlers against recording doubles without an OpenGL context.
    public static boolean enabled = true;
    public static class Layer {
        static final Layer overlay = new Layer();
        public static Layer guiOverlay() { return overlay; }
        public boolean sortOnUpload() { return false; }
        public boolean canConsolidateConsecutiveGeometry() { return true; }
    }
    public static class Source implements HudBarState {
        public final Map<Object,Object> startedBuilders = new HashMap<>();
        public boolean homelab$emptyBuffers() { return false; }
    }
    public static class Gui {
        public Source source;
        public boolean managed, fail;
        public List<Integer> draws = new ArrayList<>();
        public Source bufferSource() { return source; }
        public void fill(Layer type, int x, int y, int right, int bottom, int color) {
            if (fail) throw new IllegalStateException("injected draw failure");
            draws.add(color);
            if (!managed) draws.add(null);
        }
    }

    static Class<?> handler(String name, String result, Class<?> base) throws Exception {
        String input = PERF + "mixin/" + name;
        var map = Map.of(input, result, GUI, "HudBarGui", TYPE, "HudBarCheck$Layer",
            BUFFERS, base == Gui.class ? "HudBarCheck$Source" : result, PERF + "HudBatch", "HudBarCheck");
        var node = new ClassNode();
        new ClassReader(input).accept(new ClassRemapper(node, new SimpleRemapper(Opcodes.ASM9, map)), 0);
        node.superName = Type.getInternalName(base);
        node.access &= ~Opcodes.ACC_ABSTRACT;
        node.fields.removeIf(f -> f.name.equals("managed") || f.name.equals("startedBuilders"));
        for (var method : node.methods) {
            method.access = (method.access & ~Opcodes.ACC_PRIVATE) | Opcodes.ACC_PUBLIC;
            if (method.name.equals("<init>"))
                for (var insn : method.instructions)
                    if (insn instanceof MethodInsnNode c && c.name.equals("<init>")) c.owner = node.superName;
        }
        var writer = new ClassWriter(0);
        node.accept(writer);
        return MethodHandles.lookup().defineClass(writer.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        targets();
        var sourceClass = handler("HudBarBufferMixin", "HudBarSource", Source.class);
        var source = (Source)sourceClass.getConstructor().newInstance();
        var keys = sourceClass.getMethod("homelab$pendingLayers", SequencedMap.class);
        var fixed = new LinkedHashMap<Integer,Integer>();
        fixed.put(1, 1);
        fixed.put(3, 3);
        check(((Set<?>)keys.invoke(source, fixed)).isEmpty());
        enabled = false;
        check(keys.invoke(source, fixed) == fixed.keySet());
        enabled = true;
        var guiClass = handler("HudBarMixin", "HudBarGui", Gui.class);
        var gui = (Gui)guiClass.getConstructor().newInstance();
        var draw = guiClass.getMethod("homelab$barBackground", guiClass, Layer.class,
                int.class, int.class, int.class, int.class, int.class);
        int black = 0xff000000, color = 0xff00aa33;
        gui.source = source;
        for (int mode = 0; mode < 5; mode++) {
            enabled = mode != 1;
            gui.managed = mode == 2;
            if (mode == 3) {
                source.startedBuilders.put(3, true);
                check(keys.invoke(source, fixed) == fixed.keySet());
            }
            if (mode == 4) gui.source = new Source();
            gui.draws.clear();
            draw.invoke(gui, gui, Layer.overlay, 2, 13, 15, 15, black);
            check(gui.managed == (mode == 2));
            gui.fill(Layer.overlay, 2, 13, 11, 14, color);
            check(gui.draws.equals(mode == 0 ? Arrays.asList(black, color, null) :
                mode == 2 ? List.of(black, color) : Arrays.asList(black, null, color, null)));
        }
        source.startedBuilders.clear();
        gui.source = source;
        gui.fail = true;
        try {
            draw.invoke(gui, gui, Layer.overlay, 2, 13, 15, 15, black);
            throw new AssertionError();
        } catch (java.lang.reflect.InvocationTargetException error) {
            check(error.getCause() instanceof IllegalStateException && !gui.managed);
        }
        System.out.println("PASS: pinned draw order, combined bar, opt-out, managed mode, pending layers, custom buffers and throw safety");
    }
}
