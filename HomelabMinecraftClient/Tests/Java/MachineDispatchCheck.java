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
    // Pin the wrappers bypassed on a repeated, untransformed mechanical draw.
    // New behavior in these bodies needs review before taking the shortcut.
    static List<String> calls(MethodNode method) {
        List<String> names = new ArrayList<>();
        for (var i : method.instructions)
            if (i instanceof MethodInsnNode c) names.add(c.name);
        return names;
    }
    static void verifyRenderDispatch() throws Exception {
        String client = "net/minecraft/client/renderer/";
        String renderer = client+"blockentity/BlockEntityRenderer";
        String entity = "net/minecraft/world/level/block/entity/BlockEntity";
        String pose = "Lcom/mojang/blaze3d/vertex/PoseStack;L"+client+"MultiBufferSource;";
        String setup = "(L"+renderer+";L"+entity+";F"+pose+")V";
        var dispatcher = method(client+"blockentity/BlockEntityRenderDispatcher","setupAndRender",setup);
        require(calls(dispatcher).equals(List.of("getLevel","getBlockPos","getLightColor","render")));
        String safe = "com/simibubi/create/foundation/blockEntity/renderer/SafeBlockEntityRenderer";
        require(calls(method(safe,"render","(L"+entity+";F"+pose+"II)V"))
            .equals(List.of("isInvalid","renderSafe")));
        require(calls(method(safe,"isInvalid","(L"+entity+";)Z"))
            .equals(List.of("hasLevel","getBlockState","getBlock")));
        String draw = "(L"+kinetic+";F"+pose+"II)V";
        require(calls(method(kinetic+"Renderer","renderSafe",draw)).equals(List.of("getLevel",
            "supportsVisualization","getRenderedBlockState","getRenderType","getRotatedModel",
            "getBuffer","renderRotatingBuffer")));
        String bracket = root+"kinetics/simpleRelays/BracketedKineticBlockEntity";
        var relay = method(bracket+"Renderer","renderSafe","(L"+bracket+";F"+pose+"II)V");
        var normal = call(relay,kinetic+"Renderer","renderSafe",draw);
        require(normal.getNext().getOpcode()==Opcodes.RETURN);
        require(calls(relay).subList(0,5).equals(List.of("getLevel","supportsVisualization",
            "getBlockState","has","renderSafe")));
        var direct = method(mix+"KineticRenderMixin","homelab$drawMachine","(L"+entity+";"+pose+")Z");
        String source = client+"MultiBufferSource$BufferSource";
        String iris = "net/irisshaders/batchedentityrendering/impl/FullyBufferedMultiBufferSource";
        require(new ClassReader(iris).getSuperName().equals(source));
        boolean acceptsSubclass = false;
        for (var i : direct.instructions)
            if (i instanceof TypeInsnNode t && t.getOpcode()==Opcodes.INSTANCEOF && t.desc.equals(source))
                acceptsSubclass = true;
        require(acceptsSubclass);
        var steps = calls(direct);
        require(steps.containsAll(List.of("frameId","supportsVisualization","isShaderPackInUse",
            "isActive","homelab$stress","getLoadedCount","getLightColor","getRenderTime",
            "getSpeed","homelab$rotationPlan","getRotationOffsetForPosition","homelab$instance")));
        require(Collections.frequency(steps,"homelab$instance")==1);
        System.out.println("PASS repeated kinetic dispatch, live animation and fallback guards");
    }
    static void verifyUniformPass() throws Exception {
        String shader="net/minecraft/client/renderer/ShaderInstance";
        String uniform="com/mojang/blaze3d/shaders/Uniform";
        var apply=method(shader,"apply","()V");
        var first=call(apply,"com/mojang/blaze3d/systems/RenderSystem","assertOnRenderThread","()V");
        var unit=call(apply,uniform,"uploadInteger","(II)V");
        var list=call(apply,"java/util/List","iterator","()Ljava/util/Iterator;");
        var send=call(apply,uniform,"upload","()V");
        require(apply.instructions.indexOf(first)<apply.instructions.indexOf(unit)
            && apply.instructions.indexOf(unit)<apply.instructions.indexOf(list)
            && apply.instructions.indexOf(list)<apply.instructions.indexOf(send));
        require(calls(apply).getFirst().equals("assertOnRenderThread"));
        var vectors=List.of("rewind","glUniform1","glUniform2","glUniform3","glUniform4","valueOf","warn");
        for (String kind : List.of("uploadAsInteger","uploadAsFloat"))
            require(calls(method(uniform,kind,"()V")).equals(vectors));
        require(calls(method(uniform,"uploadAsMatrix","()V")).equals(List.of(
            "clear","glUniformMatrix2","glUniformMatrix3","glUniformMatrix4")));
        var direct=calls(method(mix+"UniformUploadMixin","homelab$uploadBound","()V"));
        require(Collections.frequency(direct,"rewind")==2 && Collections.frequency(direct,"clear")==1);
        for (int width=1; width<=4; width++) {
            require(direct.contains("nglUniform"+width+"iv") && direct.contains("nglUniform"+width+"fv"));
            if (width>1) require(direct.contains("nglUniformMatrix"+width+"fv"));
        }
        System.out.println("PASS shader thread check precedes sampler and uniform uploads, all 11 buffer shapes");
    }

    static void verifyItemPass() throws Exception {
        String client="net/minecraft/client/", renderer=client+"renderer/";
        String model=client+"resources/model/";
        var quads=method(model+"SimpleBakedModel","getQuads","(Lnet/minecraft/world/level/block/state/BlockState;"
            +"Lnet/minecraft/core/Direction;Lnet/minecraft/util/RandomSource;)Ljava/util/List;");
        require(calls(quads).equals(List.of("get")));
        List<String> fields=new ArrayList<>();
        for (var i : quads.instructions)
            if (i instanceof FieldInsnNode field) fields.add(field.name);
        require(fields.equals(List.of("unculledFaces","culledFaces")));
        String pose="Lcom/mojang/blaze3d/vertex/PoseStack;", writer="Lcom/mojang/blaze3d/vertex/VertexConsumer;";
        var lists=method(renderer+"entity/ItemRenderer","renderModelLists",
            "(L"+model+"BakedModel;Lnet/minecraft/world/item/ItemStack;II"+pose+writer+")V");
        require(calls(lists).equals(List.of("create","values","setSeed","getQuads","renderQuadList",
            "setSeed","getQuads","renderQuadList")));
        String type=renderer+"RenderType";
        require(calls(method(type,"entityCutoutNoCull","(Lnet/minecraft/resources/ResourceLocation;Z)L"+type+";"))
            .equals(List.of("valueOf","apply")));
        var init=method(type,"<clinit>","()V");
        boolean memoized=false;
        for (var i : init.instructions)
            if (i instanceof FieldInsnNode field && field.name.equals("ENTITY_CUTOUT_NO_CULL")
                    && i.getOpcode()==Opcodes.PUTSTATIC && i.getPrevious() instanceof MethodInsnNode c)
                memoized=c.name.equals("memoize") && c.owner.equals("net/minecraft/Util");
        require(memoized);
        String helpers="com/nowcent/homelab/minecraftclient/performance/";
        var pack=method(helpers+"SimpleItemMesh","capture","(L"+model+"SimpleBakedModel;[II)L"+helpers+"SimpleItemMesh;");
        require(calls(pack).containsAll(List.of("getQuads","hasColor","getVertices","getFaceNormal","getSprite")));
        require(calls(method(helpers+"MetalGeometry","simpleItem","(L"+model+"SimpleBakedModel;"+writer
            +"Lcom/mojang/blaze3d/vertex/PoseStack$Pose;IIZZ)Z")).containsAll(List.of("capture","add","pose","normal","mark")));
        System.out.println("PASS static item face order, tint guard, sprite marks, live pose and memoized cutout factory");
    }

    // Pin both the nullable section array contract and the draw operations
    // that can be bypassed after the first successful ordinary draw.
    static void verifySections() throws Exception {
        String sodium = "net/caffeinemc/mods/sodium/client/render/";
        String world = sodium+"SodiumWorldRenderer";
        String client = "net/minecraft/client/";
        String entity = "Lnet/minecraft/world/level/block/entity/BlockEntity;";
        String common = "Lcom/mojang/blaze3d/vertex/PoseStack;L"+client+"renderer/RenderBuffers;"
            +"Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;FL"+client+"renderer/MultiBufferSource$BufferSource;"
            +"DDDL"+client+"renderer/blockentity/BlockEntityRenderDispatcher;";
        String tail = "L"+client+"player/LocalPlayer;Lcom/llamalad7/mixinextras/sugar/ref/LocalBooleanRef;";
        var loop = method(world,"renderBlockEntities","("+common+tail+")V");
        var array = call(loop,sodium+"chunk/RenderSection","getCulledBlockEntities","()["+entity);
        require(array.getNext().getNext().getNext().getOpcode()==Opcodes.IFNONNULL);
        var draw = method(world,"renderBlockEntity","("+common+entity+tail+")V");
        require(calls(draw).equals(List.of("getBlockPos","pushPose","getX","getY","getZ","translate",
            "asLong","get","isEmpty","last","getProgress","crumblingBufferSource","get","getBuffer",
            "last","<init>","render","getInstance","shouldBlockEntityGlow","set","popPose")));
        var hook = method(mix+"MachineSectionMixin","homelab$section",
            "(L"+sodium+"chunk/RenderSection;"+common+tail+")["+entity);
        require(calls(hook).containsAll(List.of("getCulledBlockEntities","isEmpty","isOnRenderThread",
            "properties","unit","draw","renderBlockEntity","endOriginal","shouldBlockEntityGlow","set")));
        String section = "com/nowcent/homelab/minecraftclient/performance/MachineSection";
        require(calls(method(section,"draw","("+entity+")Z")).containsAll(List.of("getLevel",
            "isRemoved","getRenderer","isValid","homelab$stress","render")));
        var live = method(section,"render","("+entity+"Lnet/minecraft/world/level/block/state/BlockState;L"
            +section+"$Pattern;)Z");
        require(calls(live).containsAll(List.of("shouldRender","homelab$rotationPlan","getLightColor",
            "getLightEmission","getSpeed","instance")));
        System.out.println("PASS Sodium section order, damage fallback, glow, visibility and live kinetic state");
    }

    // The cached rotation constants must depend only on state and position.
    // Check both inherited entity offset implementations and stock block axes.
    static void verifyRotationPlans() throws Exception {
        String axis = "Lnet/minecraft/core/Direction$Axis;";
        String pos = "Lnet/minecraft/core/BlockPos;", vec = "Lnet/minecraft/core/Vec3i;";
        String state = "Lnet/minecraft/world/level/block/state/BlockState;";
        String relays = root+"kinetics/simpleRelays/", motor = root+"kinetics/motor/";
        var readAxis = method(kinetic+"Renderer","getRotationAxisOf","(L"+kinetic+";)"+axis);
        require(calls(readAxis).equals(List.of("getBlockState","getBlock","getBlockState","getRotationAxis")));
        var readOffset = method(kinetic+"Renderer","getRotationOffsetForPosition","(L"+kinetic+";"+pos+axis+")F");
        require(calls(readOffset).equals(List.of("getBlockState","rotationOffset","getRotationAngleOffset")));
        require(calls(method(kinetic+"Visual","rotationOffset","("+state+axis+vec+")F"))
            .equals(List.of("shouldOffset","isLargeCog")));
        require(calls(method(kinetic+"Visual","shouldOffset","("+axis+vec+")Z"))
            .equals(List.of("getX","getY","getZ")));
        var base = method(kinetic,"getRotationAngleOffset","("+axis+")I");
        require(base.instructions.size()==2 && base.instructions.getFirst().getOpcode()==Opcodes.ICONST_0
            && base.instructions.getLast().getOpcode()==Opcodes.IRETURN);
        for (String entry : List.of(motor+"CreativeMotorBlockEntity",relays+"BracketedKineticBlockEntity")) {
            while (!entry.equals(kinetic)) {
                ClassNode cls = new ClassNode();
                new ClassReader(entry).accept(cls,ClassReader.SKIP_CODE);
                require(cls.methods.stream().noneMatch(m -> m.name.equals("getRotationAngleOffset")));
                entry = cls.superName;
            }
        }
        String rotation = "("+state+")"+axis;
        require(calls(method(motor+"CreativeMotorBlock","getRotationAxis",rotation))
            .equals(List.of("getValue","getAxis")));
        require(calls(method(relays+"AbstractShaftBlock","getRotationAxis",rotation))
            .equals(List.of("getValue")));
        for (String child : List.of("ShaftBlock","CogWheelBlock","AbstractSimpleShaftBlock")) {
            ClassNode cls = new ClassNode();
            new ClassReader(relays+child).accept(cls,0);
            require(cls.methods.stream().noneMatch(m -> m.name.equals("getRotationAxis")));
            for (var m : cls.methods) for (var i : m.instructions)
                if (i instanceof FieldInsnNode f && f.getOpcode()==Opcodes.PUTFIELD && f.name.equals("isLarge"))
                    require(m.name.equals("<init>"));
        }
        var plan = method(mix+"KineticPoseCacheMixin","homelab$rotationPlan",
            "("+state+pos+")Lcom/nowcent/homelab/minecraftclient/performance/RotationPlan;");
        require(calls(plan).containsAll(List.of("getClass","getBlock","getRotationAxisOf","getRotationOffsetForPosition")));
        System.out.println("PASS stock Create rotation plans, inherited phase, immutable inputs and live speed");
    }

    // The repeated-layer lookup relies on the graph and affinity table
    // sharing one lifetime. Fail closed on changes to Iris' ordering path.
    static void verifyIrisLayers() throws Exception {
        String base = "net/irisshaders/batchedentityrendering/impl/";
        String iris = base+"FullyBufferedMultiBufferSource";
        String graph = base+"ordering/GraphTranslucencyRenderOrderManager";
        String layer = "Lnet/minecraft/client/renderer/RenderType;";
        String get = "("+layer+")Lcom/mojang/blaze3d/vertex/VertexConsumer;";
        var open = calls(method(iris,"getBuffer",get));
        require(open.subList(0,4).equals(List.of("removeReady","apply","begin","get")));
        require(open.indexOf("put") > open.indexOf("begin"));
        require(open.getLast().equals("getBuffer"));
        var ready = method(iris,"readyUp","()V");
        var reset = call(ready,base+"ordering/RenderOrderManager","reset","()V");
        require(reset.getNext().getNext() instanceof FieldInsnNode field && field.name.equals("affinities"));
        require(reset.getNext().getNext().getNext() == call(ready,"java/util/LinkedHashMap","clear","()V"));
        var begin = method(graph,"begin","("+layer+")V");
        require(calls(begin).equals(List.of("getTransparencyType","get","add","put","get","orElse","put")));
        var add = call(begin,"de/odysseus/ithaka/digraph/Digraph","add","(Ljava/lang/Object;)Z");
        require(add.getNext().getNext().getNext() instanceof FieldInsnNode group && group.name.equals("inGroup")
            && group.getNext() instanceof JumpInsnNode skip && skip.getOpcode()==Opcodes.IFEQ
            && skip.label.getNext().getOpcode()==Opcodes.RETURN);
        var lookup = calls(method(mix+"IrisMachineMixin","homelab$openLayer",get));
        require(lookup.containsAll(List.of("homelab$inGroup","solid","cutout","cutoutMipped","get","getBuffer")));
        require(lookup.indexOf("homelab$inGroup") < lookup.indexOf("get"));
        System.out.println("PASS Iris layer registration, group ordering and simultaneous reset");
    }

    public static void main(String[] args0) throws Exception {
        verifyRenderDispatch();
        verifySections();
        verifyItemPass();
        verifyUniformPass();
        verifyRotationPlans();
        verifyIrisLayers();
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
