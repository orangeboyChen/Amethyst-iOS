import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Fail if the bundled mod changes the lambda chain, inserts another operation
// in the skipped wrappers, or changes the client's synchronous executor.
final class MachineDispatchCheck {
    static final String root = "com/simibubi/create/content/";
    static final String catnip = "net/createmod/catnip/platform/";
    static final String helper = catnip+"services/PlatformHelper";
    static final String mix = "com/nowcent/homelab/minecraftclient/performance/mixin/";
    static final String pipe = root+"fluids/PipeConnection";
    static final String kinetic = root+"kinetics/base/KineticBlockEntity";
    static final String args = "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/neoforged/neoforge/fluids/FluidStack;";
    static final String dispatch = "(Ljava/util/function/Supplier;)V";

    static MethodNode method(String owner, String name, String desc) throws Exception {
        var node = new ClassNode();
        new ClassReader(owner).accept(node,ClassReader.SKIP_FRAMES|ClassReader.SKIP_DEBUG);
        return node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow(() -> new AssertionError(owner+"."+name+desc));
    }
    static void require(boolean b) { if (!b) throw new AssertionError(); }
    static MethodInsnNode call(MethodNode m, String owner, String name, String desc) {
        MethodInsnNode hit = null;
        for (var i : m.instructions)
            if (i instanceof MethodInsnNode c && c.owner.equals(owner) && c.name.equals(name) && c.desc.equals(desc)) {
                require(hit==null);
                hit = c;
            }
        if (hit == null) throw new AssertionError(m.name+" lacks "+owner+"."+name+desc);
        return hit;
    }
    static MethodNode lambda(AbstractInsnNode i, String owner) throws Exception {
        var d = (InvokeDynamicInsnNode)i;
        var h = (Handle)d.bsmArgs[1];
        require(h.getOwner().equals(owner));
        return method(owner,h.getName(),h.getDesc());
    }
    static void verify(String owner, MethodNode wrapper, String inner, String desc) throws Exception {
        var invoke = call(wrapper,helper,"executeOnClientOnly",dispatch);
        var supplier = lambda(invoke.getPrevious(),owner);
        var runnable = lambda(supplier.instructions.getLast().getPrevious(),owner);
        var target = call(runnable,owner,inner,desc);
        require(target.getNext().getOpcode()==Opcodes.RETURN);
        method(owner,inner,desc);
        int argc = Type.getArgumentTypes(desc).length;
        require(supplier.instructions.size()==argc+3 && runnable.instructions.size()==argc+3);
        if (owner.equals(pipe)) require(wrapper.instructions.size()==argc+5);
    }
    public static void main(String[] args0) throws Exception {
        var tick = method(pipe,"tickFlowProgress","(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V");
        for (String wrapper : List.of("spawnParticles","spawnSplashOnRim")) {
            String desc = "("+args+")V";
            call(tick,pipe,wrapper,desc);
            verify(pipe,method(pipe,wrapper,desc),wrapper+"Inner",desc);
            var handler = method(mix+"PipeRangeMixin",wrapper.equals("spawnParticles")?"homelab$particles":"homelab$splash",
                "(L"+pipe+";"+args+")V");
            call(handler,pipe,wrapper,desc);
            call(handler,mix+"PipeRangeMixin",wrapper+"Inner",desc);
        }
        verify(kinetic,method(kinetic,"tick","()V"),"tickAudio","()V");
        var audio = method(mix+"MachineAudioMixin","homelab$audio","(L"+helper+";Ljava/util/function/Supplier;)V");
        call(audio,mix+"MachineAudioMixin","tickAudio","()V");
        call(audio,helper,"executeOnClientOnly",dispatch);
        var executor = method(catnip+"NeoForgePlatformHelper","executeOnClientOnly",dispatch);
        List<String> calls = new ArrayList<>();
        for (var i : executor.instructions)
            if (i instanceof MethodInsnNode m) calls.add(m.owner+"."+m.name);
        require(calls.equals(List.of(helper+".getEnv",catnip+"Env.isClient","java/util/function/Supplier.get","java/lang/Runnable.run")));
        System.out.println("PASS Create pipe, splash and audio dispatch, original lambda targets and synchronous Catnip executor");
    }
}
