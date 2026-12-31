import com.google.gson.JsonParser;
import com.nowcent.homelab.minecraftclient.performance.CompactMachines;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

final class BeltVisibilityCheck {
    static final String root = "com/simibubi/create/content/kinetics/belt/";
    static final String belt = root+"BeltBlockEntity";
    static final String inventory = root+"transport/BeltInventory";
    static final String renderer = root+"BeltRenderer";
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    static List<AbstractInsnNode> body(String owner,String name,String prefix) throws Exception {
        var cls = new ClassNode();
        new ClassReader(owner).accept(cls,ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        var methods = cls.methods.stream().filter(m -> m.name.equals(name) && m.desc.startsWith(prefix)).toList();
        check(methods.size()==1);
        List<AbstractInsnNode> code = new ArrayList<>();
        for (var i : methods.getFirst().instructions) if (i.getOpcode()>=0) code.add(i);
        return code;
    }

    static void guard(List<AbstractInsnNode> code,int start,String name) {
        check(code.get(start) instanceof VarInsnNode load && load.getOpcode()==Opcodes.ALOAD && load.var==1);
        var test = code.get(start+1);
        if (name.equals("isController"))
            check(test instanceof MethodInsnNode m && m.owner.equals(belt) && m.name.equals(name) && m.desc.equals("()Z"));
        else
            check(test instanceof FieldInsnNode f && f.owner.equals(belt) && f.name.equals(name) && f.desc.equals("I"));
        var jump = (JumpInsnNode)code.get(start+2);
        check(jump.getOpcode()==Opcodes.IFNE && code.get(start+3).getOpcode()==Opcodes.RETURN);
        check(jump.label.getNext()==code.get(start+4));
    }

    static void verifyRenderer() throws Exception {
        String arg = "(L"+belt+";";
        var offscreen = body(renderer,"shouldRenderOffScreen",arg);
        check(offscreen.size()==3 && offscreen.get(1) instanceof MethodInsnNode m && m.owner.equals(belt)
            && m.name.equals("isController") && offscreen.get(2).getOpcode()==Opcodes.IRETURN);
        var local = body(renderer,"renderSafe",arg);
        check(local.get(local.size()-2) instanceof MethodInsnNode m && m.name.equals("renderItems"));
        Set<String> slopes = new HashSet<>();
        for (var op : local) {
            if (op instanceof FieldInsnNode f && f.owner.equals(root+"BeltSlope")) slopes.add(f.name);
            if (op instanceof MethodInsnNode m) check(!m.owner.equals(inventory) && !m.name.equals("getInventory"));
        }
        check(slopes.equals(Set.of("HORIZONTAL","UPWARD","DOWNWARD","VERTICAL","SIDEWAYS")));
        var items = body(renderer,"renderItems",arg);
        guard(items,0,"isController");
        guard(items,4,"beltLength");
        List<String> events = new ArrayList<>();
        for (var op : items) if (op instanceof MethodInsnNode m &&
                (m.owner.equals(inventory) || m.name.equals("getInventory") || m.name.equals("renderItem")))
            events.add(m.name);
        check(events.equals(List.of("getInventory","getTransportedItems","renderItem","getLazyClientItem",
            "getLazyClientItem","renderItem")));
        var active = body("com/nowcent/homelab/minecraftclient/performance/CompactMachines","occluded","(");
        for (int i=0; i<active.size(); i++) {
            if (!(active.get(i) instanceof MethodInsnNode m && m.owner.equals(belt) && m.name.equals("isController"))) continue;
            check(active.get(i+1) instanceof MethodInsnNode next && next.name.equals("beltRadius"));
            return;
        }
        throw new AssertionError("missing live controller lookup");
    }

    // All packaged element rotations are about block center (or zero).
    // The sphere bounds every orientation, including a rotating pulley.
    static double radius(String model) throws Exception {
        String path = "/assets/create/models/block/"+model+".json";
        double max = 0;
        try (var in = BeltVisibilityCheck.class.getResourceAsStream(path)) {
            var elements = JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("elements");
            check(!elements.isEmpty());
            for (var item : elements) {
                var element = item.getAsJsonObject();
                var rotation = element.getAsJsonObject("rotation");
                if (rotation!=null && rotation.get("angle").getAsDouble()!=0) {
                    check(!rotation.has("rescale") || !rotation.get("rescale").getAsBoolean());
                    for (var center : rotation.getAsJsonArray("origin")) check(center.getAsDouble()==8);
                }
                for (int corner=0; corner<8; corner++) {
                    double d = 0;
                    for (int axis=0; axis<3; axis++) {
                        var p = element.getAsJsonArray((corner&(1<<axis))==0 ? "from" : "to");
                        double offset = (p.get(axis).getAsDouble()-8)/16;
                        d += offset*offset;
                    }
                    max = Math.max(max,Math.sqrt(d));
                }
            }
        }
        return max;
    }

    enum Load { UNLOADED, EMPTY, CARGO, LAZY, BOTH }
    public static void main(String[] args) throws Exception {
        verifyRenderer();
        int cases = 0;
        Set<String> models = new HashSet<>();
        for (var slope : BeltSlope.values()) for (var part : BeltPart.values()) {
            boolean diagonal = slope==BeltSlope.UPWARD || slope==BeltSlope.DOWNWARD;
            String piece = switch (part) { case START -> "start"; case END -> "end"; default -> "middle"; };
            models.add("belt/"+(diagonal ? "diagonal_" : "")+piece);
            if (!diagonal) models.add("belt/"+piece+"_bottom");
            if (part!=BeltPart.MIDDLE) models.add("belt_pulley");
            // A controller may gain cargo immediately after an empty draw.
            // In the fixture, unloaded means zero length and no inventory.
            for (boolean controller : new boolean[]{true,false}) for (var load : Load.values()) {
                float radius = CompactMachines.beltRadius(controller);
                check(radius==(controller ? 0f : 1.5f));
                int length = load==Load.UNLOADED ? 0 : 16;
                int transported = load==Load.CARGO || load==Load.BOTH ? 3 : 0;
                int lazy = load==Load.LAZY || load==Load.BOTH ? 1 : 0;
                int draws = controller && length>0 ? transported+lazy : 0;
                if (draws>0) check(radius==0);
                if (radius>0) check(draws==0);
                cases++;
            }
        }
        check(models.size()==10 && cases==200);
        double largest = 0;
        for (String name : models) largest = Math.max(largest,radius(name));
        check(largest<CompactMachines.beltRadius(false));
        System.out.println("PASS Create renderItems guards, transported and lazy branches, "+cases+
            " fixture cases, "+models.size()+" belt models, max corner radius "+largest);
    }
}
