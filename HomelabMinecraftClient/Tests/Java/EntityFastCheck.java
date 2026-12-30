package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.EntityFastSlots;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import com.nowcent.homelab.minecraftclient.performance.EntityFastPalette;
import net.minecraft.util.SimpleBitStorage;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

public final class EntityFastCheck {
    private static void slots() throws Exception {
        var slots = new AtomicReferenceArray<Object>(81);
        var local = new EntityFastSlots(slots.length());
        var random = new Random(731);
        for (int k = 0; k < 100000; k++) {
            int i = random.nextInt(slots.length());
            Object old = slots.get(i);
            Object value = random.nextBoolean() ? new Object() : null;
            if (local.read(slots, i) != old) throw new AssertionError("stale read");
            if (random.nextBoolean()) {
                if (local.replace(slots, i, value) != old) throw new AssertionError("stale replace");
            } else {
                boolean match = random.nextBoolean();
                if (local.compare(slots, i, match ? old : new Object(), value) != match)
                    throw new AssertionError("compare");
                if (!match) value = old;
            }
            if (slots.get(i) != value || local.read(slots, i) != value)
                throw new AssertionError("slot " + i);
        }
        Object external = new Object();
        Thread worker = new Thread(() -> local.replace(slots, 7, external));
        worker.start();
        worker.join();
        if (local.read(slots, 7) != external) throw new AssertionError("foreign write");
        slots.set(7, null);
        if (local.read(slots, 7) != null) throw new AssertionError("mirror not retired");
    }

    private static void sections() throws Exception {
        var actual = new ArrayList<Long>();
        var map = new Long2ObjectOpenHashMap<EntitySection<EntityAccess>>() {
            @Override public EntitySection<EntityAccess> get(long key) {
                actual.add(key);
                return null;
            }
        };
        var mixin = new EntityFastSectionsMixin<EntityAccess>() {};
        var type = EntityFastSectionsMixin.class;
        var field = type.getDeclaredField("sections");
        field.setAccessible(true);
        field.set(mixin, map);
        var query = type.getDeclaredMethod("homelab$nearby", AABB.class,
            AbortableIterationConsumer.class, CallbackInfo.class);
        query.setAccessible(true);
        var random = new Random(570);
        for (int k = 0; k < 50000; k++) {
            int x = random.nextInt(96) - 48, y = random.nextInt(96) - 48, z = random.nextInt(96) - 48;
            int size = k % 31 == 0 ? 48 : random.nextInt(12);
            var box = new AABB(x, y, z, x + size, y + size, z + size);
            var ci = new CallbackInfo("query", true);
            actual.clear();
            query.invoke(mixin, box, null, ci);
            if (size == 48) {
                if (ci.isCancelled() || !actual.isEmpty()) throw new AssertionError("wide query");
                continue;
            }
            var expected = new TreeSet<Long>();
            for (int i = (x - 2) >> 4; i <= (x + size + 2) >> 4; i++)
                for (int j = (y - 4) >> 4; j <= (y + size) >> 4; j++)
                    for (int l = (z - 2) >> 4; l <= (z + size + 2) >> 4; l++)
                        expected.add(SectionPos.asLong(i, j, l));
            if (!ci.isCancelled() || !actual.equals(new ArrayList<>(expected)))
                throw new AssertionError("section order at " + box);
        }
    }

    private static void palette() throws Exception {
        var node = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader("net/minecraft/world/level/chunk/PalettedContainer").accept(node, 0);
        int hits = 0;
        for (var m : node.methods) if (m.name.equals("get") && m.desc.equals("(III)Ljava/lang/Object;"))
            for (var insn : m.instructions)
                if (insn instanceof org.objectweb.asm.tree.MethodInsnNode call && call.owner.equals(node.name)
                        && call.name.equals("get") && call.desc.equals("(I)Ljava/lang/Object;")) hits++;
        if (hits != 1) throw new AssertionError("palette target");
        var ids = new net.minecraft.core.IdMapper<Object>();
        var values = new ArrayList<Object>();
        for (int i=0; i<16; ++i) {
            var value = new Object();
            values.add(value);
            ids.add(value);
        }
        var palette = net.minecraft.world.level.chunk.LinearPalette.create(4,ids,null,values);
        if (EntityFastPalette.create(ids,new net.minecraft.util.ZeroBitStorage(4096),palette).read(4095)
                != values.getFirst()) throw new AssertionError("zero");
        if (EntityFastPalette.create(ids,new SimpleBitStorage(4,64),palette) != null)
            throw new AssertionError("biome");
        var custom = new SimpleBitStorage(4,4096) { @Override public int get(int i) { return 0; } };
        if (EntityFastPalette.create(ids,custom,palette) != null) throw new AssertionError("custom");
        var random = new Random(817);
        for (int bits=4; bits<=32; ++bits) {
            var storage = new SimpleBitStorage(bits,4096);
            var view = EntityFastPalette.create(storage,storage,palette);
            if (view.source != storage) throw new AssertionError("snapshot");
            for (int i=0; i<4096; ++i) storage.set(i, random.nextInt(16));
            for (int i=0; i<4096; ++i) {
                if (view.read(i) != palette.valueFor(storage.get(i))) throw new AssertionError("packed");
                storage.set(i, random.nextInt(16));
                if (view.read(i) != palette.valueFor(storage.get(i))) throw new AssertionError("live");
            }
        }
        System.out.println("PASS packed palette target, 237568 live reads, zero storage and custom fallback");
    }

    private static void frost() throws Exception {
        var living = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader("net/minecraft/world/entity/LivingEntity").accept(living, 0);
        var tick = living.methods.stream().filter(m -> m.name.equals("aiStep") && m.desc.equals("()V"))
            .findFirst().orElseThrow();
        var guard = living.methods.stream().filter(m -> m.name.equals("tryAddFrost") && m.desc.equals("()V"))
            .findFirst().orElseThrow();
        var order = new ArrayList<String>();
        for (var insn : tick.instructions)
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode m
                    && (m.name.equals("removeFrost") || m.name.equals("tryAddFrost"))) order.add(m.name);
        if (!order.equals(List.of("removeFrost","tryAddFrost"))) throw new AssertionError("frost order");
        // Both air and non-positive frozen ticks must lead straight to the
        // same return, before the first attribute lookup in the bundled jar.
        var prefix = new ArrayList<String>();
        org.objectweb.asm.tree.LabelNode end = null;
        for (var insn : guard.instructions) {
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode m) prefix.add(m.name);
            if (insn instanceof org.objectweb.asm.tree.JumpInsnNode jump) {
                if (end == null) {
                    if (jump.getOpcode() != org.objectweb.asm.Opcodes.IFNE) throw new AssertionError("air");
                    end = jump.label;
                } else {
                    if (jump.label != end || jump.getOpcode() != org.objectweb.asm.Opcodes.IFLE)
                        throw new AssertionError("frozen guard");
                    break;
                }
            }
        }
        if (!prefix.equals(List.of("getBlockStateOnLegacy","isAir","getTicksFrozen")) || end == null)
            throw new AssertionError("frost prefix " + prefix);
        var next = end.getNext();
        while (next.getOpcode() < 0) next = next.getNext();
        if (next.getOpcode() != org.objectweb.asm.Opcodes.RETURN) throw new AssertionError("frost tail");
        System.out.println("PASS unfrozen mob guard, powder-snow modifier removal and application order");
    }

    private static void targets() throws Exception {
        // The mirror requires all mutations to go through the two replace overloads.
        var counts = new HashMap<String, Integer>();
        // Mixin's selector can stop at the first overload. Check the actual
        // annotation against the descriptor that contains each array write.
        var mixin = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(EntityFastChunkSlotsMixin.class.getName()).accept(mixin, 0);
        var selectors = new HashMap<String, String>();
        for (var method : mixin.methods) {
            if (method.visibleAnnotations == null) continue;
            for (var annotation : method.visibleAnnotations) {
                if (!annotation.desc.endsWith("/Redirect;")) continue;
                var target = (List<?>)annotation.values.get(annotation.values.indexOf("method") + 1);
                var at = (org.objectweb.asm.tree.AnnotationNode)annotation.values.get(annotation.values.indexOf("at") + 1);
                selectors.put((String)at.values.get(at.values.indexOf("target") + 1), (String)target.getFirst());
            }
        }
        for (String owner : List.of("net/minecraft/client/multiplayer/ClientChunkCache$Storage",
                "net/minecraft/client/multiplayer/ClientChunkCache",
                "net/minecraft/world/level/chunk/LevelChunk", "net/minecraft/world/level/Level")) {
            var node = new org.objectweb.asm.tree.ClassNode();
            new org.objectweb.asm.ClassReader(owner).accept(node, 0);
            for (var method : node.methods) {
                for (var insn : method.instructions) {
                    if (!(insn instanceof org.objectweb.asm.tree.MethodInsnNode call)) continue;
                    if (owner.endsWith("Level") && call.owner.equals(owner) && call.name.equals("isOutsideBuildHeight")
                            && (method.name.equals("getBlockState") || method.name.equals("getFluidState")))
                        counts.merge("bounds", 1, Integer::sum);
                    if (owner.endsWith("/LevelChunk") && call.owner.equals(owner) && call.name.equals("getSectionIndex")
                            && (method.name.equals("getBlockState") || method.name.equals("getFluidState")))
                        counts.merge("index", 1, Integer::sum);
                    if (!call.owner.equals("java/util/concurrent/atomic/AtomicReferenceArray")) continue;
                    if (call.name.equals("get") && method.name.equals("getChunk")) counts.merge("read", 1, Integer::sum);
                    if (Set.of("get", "<init>", "length").contains(call.name)) continue;
                    if (!owner.endsWith("$Storage") || !method.name.equals("replace"))
                        throw new AssertionError("unchecked storage mutation " + method.name + " " + call.name);
                    String invoke = "L" + call.owner + ";" + call.name + call.desc;
                    if (!(method.name + method.desc).equals(selectors.get(invoke)))
                        throw new AssertionError("ambiguous storage overload for " + invoke);
                    counts.merge(call.name, 1, Integer::sum);
                }
            }
        }
        if (!counts.equals(Map.of("bounds", 2, "index", 2, "read", 1, "compareAndSet", 1, "getAndSet", 1)))
            throw new AssertionError("redirects " + counts);
    }

    // The dry-eye shortcut is safe only after both vanilla and NeoForge
    // have retired the previous tick's fluid state.
    private static void eyeFluidOrder() throws Exception {
        var entity = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader("net/minecraft/world/entity/Entity").accept(entity, 0);
        var method = entity.methods.stream().filter(m -> m.name.equals("updateFluidOnEyes")
            && m.desc.equals("()V")).findFirst().orElseThrow();
        List<String> order = new ArrayList<>();
        for (var instruction : method.instructions) {
            if (instruction instanceof org.objectweb.asm.tree.FieldInsnNode field) {
                if (field.getOpcode() == org.objectweb.asm.Opcodes.PUTFIELD) order.add("write " + field.name);
                if (field.name.equals("EMPTY_TYPE")) order.add("empty");
            }
            if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode call &&
                    Set.of("clear", "getEyeY", "getFluidState", "getHeight", "getFluidType").contains(call.name))
                order.add(call.name);
        }
        if (!order.equals(List.of("write wasEyeInWater", "clear", "empty", "write forgeFluidTypeOnEyes",
                "getEyeY", "getFluidState", "getHeight", "getFluidType", "write forgeFluidTypeOnEyes")))
            throw new AssertionError("Unexpected eye fluid update order " + order);
        System.out.println("PASS previous water flag, tag clear and NeoForge reset precede the eye probe");
    }

    // The redirect replaces only the inherited position/rotation helper.
    // Recheck the pinned game before allowing a new override or side effect.
    static void normalMobSteps() throws Exception {
        String base = "net/minecraft/world/entity/";
        String name = "lerpPositionAndRotationStep", desc = "(IDDDDD)V";
        for (String mob : java.util.List.of("Cow", "Sheep", "Pig", "Chicken")) {
            String type = base+"animal/"+mob;
            while (!type.equals(base+"Entity")) {
                var node = new org.objectweb.asm.tree.ClassNode();
                new org.objectweb.asm.ClassReader(type).accept(node, org.objectweb.asm.ClassReader.SKIP_CODE);
                if (node.methods.stream().anyMatch(m -> m.name.equals(name) && m.desc.equals(desc)))
                    throw new AssertionError("Custom interpolation on "+type);
                type = node.superName;
            }
        }
        var entity = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(base+"Entity").accept(entity,0);
        var step = entity.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        var calls = new java.util.ArrayList<String>();
        for (var i : step.instructions)
            if (i instanceof org.objectweb.asm.tree.MethodInsnNode call) calls.add(call.name);
        if (!calls.equals(java.util.List.of("getX","lerp","getY","lerp","getZ","lerp",
                "getYRot","rotLerp","getXRot","lerp","setPos","setRot")))
            throw new AssertionError("Unexpected motion hooks "+calls);
        System.out.println("PASS four vanilla mobs inherit the same interpolation and position setters");
    }

    private static org.objectweb.asm.tree.AbstractInsnNode nextOperation(org.objectweb.asm.tree.AbstractInsnNode i) {
        do { i = i.getNext(); } while (i != null && i.getOpcode() < 0);
        return i;
    }

    private static void movementQueries() throws Exception {
        var entity = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader("net/minecraft/world/entity/Entity").accept(entity, 0);
        var move = entity.methods.stream().filter(m -> m.name.equals("move")).findFirst().orElseThrow();
        int pairs = 0;
        for (var i : move.instructions) {
            if (i instanceof org.objectweb.asm.tree.MethodInsnNode c && c.name.equals("getBlockStatesIfLoaded")) {
                if (!(nextOperation(i) instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode test)
                        || !test.name.equals("test") || !(nextOperation(test) instanceof org.objectweb.asm.tree.MethodInsnNode end)
                        || !end.owner.equals("java/util/stream/Stream") || !end.name.equals("noneMatch"))
                    throw new AssertionError("movement stream escapes");
                if (!test.desc.equals("()Ljava/util/function/Predicate;")
                        || !(test.bsmArgs[1] instanceof org.objectweb.asm.Handle body)
                        || !body.getDesc().equals("(Lnet/minecraft/world/level/block/state/BlockState;)Z")
                        || !itemCalls(body.getOwner(), body.getName(), body.getDesc())
                            .equals(List.of("FIRE", "is", "LAVA", "is")))
                    throw new AssertionError("Movement fire predicate dependencies changed");
                pairs++;
            }
        }
        if (pairs != 1) throw new AssertionError("movement stream count");
        var section = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader("net/minecraft/world/level/entity/EntitySection").accept(section, 0);
        var query = section.methods.stream().filter(m -> m.name.equals("getEntities")
                && m.desc.startsWith("(Lnet/minecraft/world/phys/AABB;")).findFirst().orElseThrow();
        var calls = new ArrayList<String>();
        for (var i : query.instructions)
            if (i instanceof org.objectweb.asm.tree.MethodInsnNode c) calls.add(c.name);
        if (!calls.equals(List.of("iterator","hasNext","next","getBoundingBox","intersects","accept","shouldAbort")))
            throw new AssertionError("entity iterator escaped or changed "+calls);
        var random = new Random(2000);
        for (int n=0; n<5000; ++n) {
            double x = random.nextInt(96)-48+random.nextDouble();
            double y = random.nextInt(96)-48+random.nextDouble();
            double z = random.nextInt(96)-48+random.nextDouble();
            var box = new AABB(x,y,z,Math.ceil(x)+n%2,y+random.nextDouble()*3,z+random.nextDouble()*2);
            var order = new ArrayList<Long>();
            for (int k=(int)Math.floor(box.minZ); k<=Math.floor(box.maxZ); k++)
                for (int j=(int)Math.floor(box.minY); j<=Math.floor(box.maxY); j++)
                    for (int i=(int)Math.floor(box.minX); i<=Math.floor(box.maxX); i++)
                        order.add(net.minecraft.core.BlockPos.asLong(i,j,k));
            var original = net.minecraft.core.BlockPos.betweenClosedStream(box)
                .map(pos -> pos.asLong()).toList();
            if (!original.equals(order)) throw new AssertionError("movement box "+box);
        }
        System.out.println("PASS read-only entity iteration, movement predicate and 5000 inclusive block traversals");
    }

    private static List<String> itemCalls(String owner, String name, String desc) throws Exception {
        var node = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(owner).accept(node,0);
        var method = node.methods.stream().filter(m -> m.name.equals(name) && m.desc.startsWith(desc))
            .findFirst().orElseThrow();
        var calls = new ArrayList<String>();
        for (var insn: method.instructions) {
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode c) calls.add(c.name);
            if (insn instanceof org.objectweb.asm.tree.FieldInsnNode f) calls.add(f.name);
        }
        return calls;
    }

    private static void itemSupport() throws Exception {
        String holder = "net/minecraft/core/Holder$Reference";
        String isTag = "(Lnet/minecraft/tags/TagKey;)Z";
        if (!itemCalls(holder,"bindTags","(").equals(List.of("copyOf","tags"))
                || !itemCalls(holder,"is",isTag).equals(List.of("tags","contains"))
                || !itemCalls("net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase","is",isTag)
                    .equals(List.of("getBlock","builtInRegistryHolder","is")))
            throw new AssertionError("Block tags no longer read from a replaced immutable set");
        if (Collections.frequency(itemCalls("net/minecraft/world/entity/Entity","getOnPos","(F)"),
                "collisionExtendsVertically") != 1)
            throw new AssertionError("Item support vertical extension dispatch changed");
        var calls = itemCalls("net/neoforged/neoforge/common/extensions/IBlockExtension",
            "collisionExtendsVertically","(");
        if (!calls.equals(List.of("FENCES","is","WALLS","is","self")))
            throw new AssertionError("Vertical extension depends on more than block tags/type " + calls);
        System.out.println("PASS item support tag replacement and NeoForge vertical extension dispatch");
    }

    private static void dryFootprint() throws Exception {
        var footprint = new com.nowcent.homelab.minecraftclient.performance.CollisionSection.DryFootprint();
        Random r = new Random(52);
        for (int k=0; k<50000; k++) {
            int x=r.nextInt(64)-32, y=r.nextInt(64)-32, z=r.nextInt(64)-32;
            footprint.set(x,y,z,2,3,2);
            double a=x-.5+r.nextDouble()*2, b=y-.5+r.nextDouble()*3, c=z-.5+r.nextDouble()*2;
            var box = new AABB(a,b,c,a+.75,b+1.5,c+.75);
            var d=box.deflate(.001);
            boolean expected = Math.floor(d.minX)>=x && Math.ceil(d.maxX)<=x+2
                && Math.floor(d.minY)>=y && Math.ceil(d.maxY)<=y+3
                && Math.floor(d.minZ)>=z && Math.ceil(d.maxZ)<=z+2;
            if (footprint.covers(box)!=expected) throw new AssertionError("footprint "+box);
        }
        String base = "net/minecraft/world/entity/";
        for (String mob: List.of("animal/Cow","animal/Sheep","animal/Chicken","animal/Pig","item/ItemEntity")) {
            String type=base+mob;
            while (!type.equals(base+"Entity")) {
                var klass = new org.objectweb.asm.tree.ClassNode();
                new org.objectweb.asm.ClassReader(type).accept(klass,0);
                if (klass.methods.stream().anyMatch(m -> Set.of("isInFluidType","updateFluidHeightAndDoFluidPushing",
                        "updateInWaterStateAndDoWaterCurrentPushing","updateInWaterStateAndDoFluidPushing").contains(m.name)))
                    throw new AssertionError("Fluid override on "+type);
                type=klass.superName;
            }
        }
        var node = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(base+"Entity").accept(node,0);
        var method=node.methods.stream().filter(m -> m.name.equals("updateInWaterStateAndDoFluidPushing"))
            .findFirst().orElseThrow();
        var calls=new ArrayList<String>();
        for (var i: method.instructions) if (i instanceof org.objectweb.asm.tree.MethodInsnNode c) calls.add(c.name);
        if (!calls.subList(0,4).equals(List.of("clear","clear","updateInWaterStateAndDoWaterCurrentPushing","isInFluidType")))
            throw new AssertionError("Fluid resets changed "+calls);
        System.out.println("PASS 50000 dry footprint bounds, five inherited fluid paths and both height map resets");
    }

    private static void livestockGuards() throws Exception {
        String base = "net/minecraft/world/entity/";
        var living = new ClassNode();
        new org.objectweb.asm.ClassReader(base+"LivingEntity").accept(living,0);
        var tick = living.methods.stream().filter(m -> m.name.equals("baseTick")).findFirst().orElseThrow();
        int alive = 0;
        JumpInsnNode branch = null;
        var calls = new ArrayList<String>();
        for (var i : tick.instructions) {
            if (branch != null && i == branch.label) break;
            if (!(i instanceof MethodInsnNode c)) continue;
            if (branch != null) calls.add(c.name);
            if (c.owner.equals(living.name) && c.name.equals("isAlive") && ++alive == 2)
                branch = (JumpInsnNode)nextOperation(i);
        }
        if (branch == null || branch.getOpcode() != Opcodes.IFEQ ||
                !calls.equals(List.of("isInWaterRainOrBubble", "isInFluidType", "extinguishFire")))
            throw new AssertionError("Unexpected fire guard "+calls);
        for (String target : List.of("aiStep", "travel")) {
            int count = 0;
            for (var m : living.methods) if (m.name.equals(target))
                for (var i : m.instructions)
                    if (i instanceof MethodInsnNode c && c.owner.equals(living.name)
                            && c.name.equals("isControlledByLocalInstance") && c.desc.equals("()Z")) count++;
            if (count != 1) throw new AssertionError("Control target "+target);
        }
        var entity = new ClassNode();
        new org.objectweb.asm.ClassReader(base+"Entity").accept(entity,0);
        var extinguish = entity.methods.stream().filter(m -> m.name.equals("extinguishFire")).findFirst().orElseThrow();
        var side = Arrays.stream(extinguish.instructions.toArray())
            .filter(i -> i instanceof FieldInsnNode f && f.name.equals("isClientSide")).findFirst().orElseThrow();
        var client = (JumpInsnNode)nextOperation(side);
        var clear = (MethodInsnNode)nextOperation(nextOperation(client.label));
        if (client.getOpcode() != Opcodes.IFNE || !clear.name.equals("clearFire")
                || nextOperation(clear).getOpcode() != Opcodes.RETURN) throw new AssertionError("Client fire hook");
        var reset = entity.methods.stream().filter(m -> m.name.equals("clearFire")).findFirst().orElseThrow();
        var zero = nextOperation(nextOperation(reset.instructions.getFirst()));
        if (zero.getOpcode() != Opcodes.ICONST_0 || !(nextOperation(zero) instanceof MethodInsnNode setter)
                || !setter.name.equals("setRemainingFireTicks")) throw new AssertionError("Fire reset");
        for (String mob : List.of("Cow","Chicken","Sheep","Pig")) {
            String type = base+"animal/"+mob;
            while (!type.equals(entity.name)) {
                var node = new ClassNode();
                new org.objectweb.asm.ClassReader(type).accept(node,0);
                for (var m : node.methods) {
                    if (Set.of("clearFire","setRemainingFireTicks","getRemainingFireTicks","extinguishFire",
                            "isControlledByLocalInstance","isVehicle").contains(m.name)
                            || m.name.equals("getControllingPassenger") && !type.equals(base+"animal/Pig") && !type.equals(base+"Mob")
                            || m.name.equals("isEffectiveAi") && !type.equals(base+"Mob"))
                        throw new AssertionError("Unexpected override "+type+"."+m.name);
                }
                type = node.superName;
            }
        }
        System.out.println("PASS client extinguish branch and both livestock control guards");
    }

    private static void chunkWindow() throws Exception {
        var window = new com.nowcent.homelab.minecraftclient.performance.EntityFastChunkWindow<int[]>();
        var random = new Random(56);
        var container = new Object();
        if (window.begin(null) >= 0) throw new AssertionError("no plot context");
        for (int i=0; i<50000; ++i) {
            int x = random.nextInt(), z = random.nextInt();
            int stamp = window.begin(container);
            int[] live = {i};
            window.put(stamp,x,z,live);
            ++live[0];
            if (window.find(x,z)[0] != i+1 || window.find(x+8,z) != null || window.find(x,z-8) != null)
                throw new AssertionError("chunk alias or frozen state");
            if ((i&1)==0) window.invalidate();
            else window.begin(container = new Object());
            window.put(stamp,x,z,live);
            if (window.find(x,z) != null) throw new AssertionError("reentrant publication");
        }
        int[] foreign = {0};
        var worker = new Thread(() -> {
            foreign[0] = window.begin(new Object());
            window.invalidate();
        });
        worker.start();
        worker.join();
        if (foreign[0] >= 0 || window.begin(container) >= 0) throw new AssertionError("foreign chunk mutation");
        String cache = "net/minecraft/client/multiplayer/ClientChunkCache";
        var storage = new ClassNode();
        new org.objectweb.asm.ClassReader(cache+"$Storage").accept(storage,0);
        if (storage.fields.stream().noneMatch(f -> f.name.equals("this$0") && f.desc.equals("L"+cache+";")))
            throw new AssertionError("storage owner");
        var source = new ClassNode();
        new org.objectweb.asm.ClassReader(cache).accept(source,0);
        for (var m : source.methods) for (var op : m.instructions) {
            if (op instanceof FieldInsnNode f && f.getOpcode() == Opcodes.PUTFIELD
                    && Set.of("storage","viewCenterX","viewCenterZ").contains(f.name)
                    && !Set.of("<init>","updateViewRadius","updateViewCenter").contains(m.name))
                throw new AssertionError("uncaught view mutation "+m.name);
            if (m.name.equals("getChunk") && m.desc.endsWith("/LevelChunk;")
                    && op instanceof VarInsnNode v && v.var == 3)
                throw new AssertionError("status-dependent client chunk");
        }
        System.out.println("PASS 50000 live chunk aliases, plot changes, reentry, view updates and foreign writers");
    }

    public static void main(String[] args) throws Exception {
        chunkWindow();
        livestockGuards();
        movementQueries();
        normalMobSteps();
        System.setProperty("java.vm.name", "Zero test");
        palette();
        frost();
        eyeFluidOrder();
        itemSupport();
        dryFootprint();
        targets();
        slots();
        sections();
        System.out.println("PASS: redirect targets, 100000 slot mutations, foreign-writer fallback and 50000 section queries");
    }
}
