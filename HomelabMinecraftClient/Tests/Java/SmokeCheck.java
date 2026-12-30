import com.nowcent.homelab.minecraftclient.performance.SmokeBudget;
import java.util.ArrayList;
import java.util.Random;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class SmokeCheck {
    private static final class Puff {
        int remaining;
        Puff(int remaining) { this.remaining = remaining; }
        boolean alive() { return remaining > 0; }
    }

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError();
    }

    static MethodNode method(String owner, String name) throws Exception {
        var node = new ClassNode();
        new ClassReader("net/minecraft/" + owner).accept(node, 0);
        return node.methods.stream().filter(m -> m.name.equals(name) && (m.access & 0x40) == 0)
            .findFirst().orElseThrow();
    }

    static void targets() throws Exception {
        var tick = method("world/level/block/entity/CampfireBlockEntity", "particleTick");
        int calls = 0, cooking = 0;
        for (var insn : tick.instructions) {
            if (insn instanceof MethodInsnNode c && c.name.equals("makeParticles")) calls++;
            if (insn instanceof FieldInsnNode f && f.name.equals("SMOKE")) cooking++;
        }
        check(calls == 1 && cooking == 1);
        check(method("client/particle/CampfireSmokeParticle$CosyProvider", "createParticle")
            .desc.equals("(Lnet/minecraft/core/particles/SimpleParticleType;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDD)Lnet/minecraft/client/particle/Particle;"));
        check(method("client/particle/ParticleEngine", "clearParticles").desc.equals("()V"));
    }

    public static void main(String[] args) throws Exception {
        targets();
        var slots = new SmokeBudget<Puff>();
        var active = new ArrayList<Puff>();
        var random = new Random(9184);
        int accepted = 0, denied = 0;
        for (int tick = 0; tick < 10000; tick++) {
            if (tick % 777 == 0) {
                slots.clear();
                active.clear();
            }
            for (var p : active) p.remaining--;
            active.removeIf(p -> !p.alive());
            for (int n = 0; n < 10; n++) {
                var smoke = new Puff(80 + random.nextInt(50));
                boolean added = slots.admit(smoke, Puff::alive);
                check(added == (active.size() < SmokeBudget.LIMIT));
                if (added) {
                    active.add(smoke);
                    accepted++;
                } else denied++;
            }
        }
        check(accepted > 1000 && denied > 90000);
        System.out.println("PASS: pinned smoke targets, 100000 admissions, lifecycle and reset");
    }
}
