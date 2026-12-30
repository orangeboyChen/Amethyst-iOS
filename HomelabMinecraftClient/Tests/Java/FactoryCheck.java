import com.nowcent.homelab.minecraftclient.performance.FactoryPathTransform;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.TemplateMesh;
import net.minecraft.core.Direction;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class FactoryCheck {
    static final float turn = (float)Math.PI;
    static final FactoryPathTransform path = new FactoryPathTransform();

    private static SuperByteBuffer buffer() {
        return new ShadeSeparatingSuperByteBuffer(new TemplateMesh(new int[36]));
    }

    private static void original(SuperByteBuffer part, float y, float x) {
        part.rotateCentered(y, Direction.UP).rotateCentered(x, Direction.EAST).rotateCentered(turn, Direction.UP);
    }

    private static MethodNode single(String owner, String name, String desc, boolean isStatic) throws Exception {
        var node = new ClassNode();
        new ClassReader(owner).accept(node, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        var found = node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc)
            && ((m.access & Opcodes.ACC_STATIC) != 0) == isStatic).toList();
        if (found.size() != 1) throw new AssertionError(owner+"."+name+desc);
        return found.getFirst();
    }

    private static void requireCall(MethodNode method,String owner,String name,String desc) {
        int calls = 0;
        for (var insn : method.instructions)
            if (insn instanceof MethodInsnNode c && c.owner.equals(owner)
                && c.name.equals(name) && c.desc.equals(desc)) calls++;
        if (calls != 1) throw new AssertionError(method.name+" expected a single call to "+owner+"."+name);
    }

    // Check the descriptors of the shipped handlers against the pinned mod.
    private static void targets() throws Exception {
        String create = "com/simibubi/create/content/";
        String panel = create + "logistics/factoryBoard/FactoryPanel";
        String pipe = create + "fluids/pipes/";
        String mix = "com/nowcent/homelab/minecraftclient/performance/mixin/";
        String common = "FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II";
        String args = "L"+panel+"Behaviour;L"+panel+"Connection;"+common;
        var pathMethod = single(panel+"Renderer", "renderPath", "("+args+")V", true);
        single(mix+"PathVisibilityMixin", "homelab$pathVisibility", "(Ljava/util/List;"+args+")Ljava/util/List;", true);
        String getPath = "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;L"
            +panel+"Position;)Ljava/util/List;";
        requireCall(pathMethod,panel+"Connection","getPath",getPath);
        args = "(L"+pipe+"StraightPipeBlockEntity;"+common;
        single(pipe+"TransparentStraightPipeRenderer", "renderSafe", args+")V", false);
        String callback = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";
        single(mix+"PipeVisibilityMixin", "homelab$pipe", args+callback+";)V", false);
        String frame = "(Lnet/minecraft/world/entity/decoration/ItemFrame;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            +"Lnet/minecraft/client/renderer/MultiBufferSource;I";
        var draw = single("net/minecraft/client/renderer/entity/ItemFrameRenderer","render",frame+")V",false);
        single(mix+"ItemFrameMixin","homelab$frameVisible",frame+callback+";)V",false);
        String blockRenderer = "net/minecraft/client/renderer/block/ModelBlockRenderer";
        String params = "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;"
            +"Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/resources/model/BakedModel;FFFII)V";
        requireCall(draw,blockRenderer,"renderModel","("+params);
        single(mix+"ItemFrameMixin","homelab$frameMesh","(L"+blockRenderer+";"+params,false);
        boolean labels = false, firstPush = false;
        for (var insn : draw.instructions) if (insn instanceof MethodInsnNode c) {
            if (c.name.equals("render") && c.owner.endsWith("/EntityRenderer")) labels = true;
            if (c.name.equals("pushPose")) {
                firstPush = true;
                if (!labels) throw new AssertionError("label hook must precede frame culling");
                break;
            }
        }
        if (!firstPush) throw new AssertionError("missing frame pose");
        single(panel+"Renderer","renderSafe","(L"+panel+"BlockEntity;"+common+")V",false);
        single(mix+"PathVisibilityMixin","homelab$panelDetail","(L"+panel+"BlockEntity;"+common+callback+";)V",false);
        single("net/minecraft/world/level/chunk/LevelChunk$BoundTickingBlockEntity","tick","()V",false);
        String provider = "Lnet/minecraft/core/HolderLookup$Provider;";
        String compound = "Lnet/minecraft/nbt/CompoundTag;";
        String item = "net/minecraft/world/item/ItemStack";
        String conveyor = create+"kinetics/chainConveyor/ChainConveyorPackage";
        var read = single(conveyor,"read","("+compound+provider+")L"+conveyor+";",true);
        requireCall(read,item,"parseOptional","("+provider+compound+")L"+item+";");
        var inventory = single("net/neoforged/neoforge/items/ItemStackHandler","deserializeNBT","("+provider+compound+")V",false);
        requireCall(inventory,item,"parse","("+provider+"Lnet/minecraft/nbt/Tag;)Ljava/util/Optional;");
        String packet = "Lnet/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket;";
        String block = "net/minecraft/world/level/block/entity/BlockEntity";
        var handler = single("net/minecraft/client/multiplayer/ClientPacketListener","lambda$handleBlockEntityData$5",
                "("+packet+"L"+block+";)V",false);
        requireCall(handler,block,"onDataPacket","(Lnet/minecraft/network/Connection;"+packet+provider+")V");
        System.out.println("PASS item frame geometry, label ordering, panel, ticker and parcel targets");
        String catnip = "net/createmod/catnip/render/";
        String bufferType = catnip+"ShadeSeparatingSuperByteBuffer";
        String renderArgs = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;";
        var mesh = single(bufferType,"renderInto",renderArgs+")V",false);
        single(mix+"CreatePreparedMeshMixin","homelab$prepareMesh",renderArgs+callback+";)V",false);
        boolean checkedEmpty = false, anchor = false;
        for (var insn : mesh.instructions) {
            if (insn instanceof MethodInsnNode c && c.name.equals("isEmpty")) checkedEmpty = true;
            if (insn instanceof FieldInsnNode f && f.owner.equals(bufferType) && f.name.equals("modelMat")
                    && f.getOpcode() == Opcodes.GETFIELD && f.desc.equals("Lorg/joml/Matrix4f;")) {
                anchor = checkedEmpty;
                break;
            }
        }
        if (!anchor) throw new AssertionError("missing Catnip pose anchor after empty check");
        System.out.println("PASS Catnip pose injection point");
        String tile = "(Lnet/minecraft/core/Direction;FFFFFLcom/mojang/blaze3d/vertex/VertexConsumer;"
            +"Lcom/mojang/blaze3d/vertex/PoseStack;IILnet/minecraft/client/renderer/texture/TextureAtlasSprite;F";
        single(catnip+"FluidRenderHelper","renderTiledFace",tile+")V",true);
        single(mix+"FluidTilesMixin","homelab$tile",tile+callback+";)V",true);
        String level = "net/minecraft/client/multiplayer/ClientLevel";
        var tick = single(level,"tickEntities","()V",false);
        single(mix+"ClientLevelMixin","homelab$pipePass","(L"+level
            +";Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)V",false);
        requireCall(tick,level,"tickBlockEntities","()V");
        String connection = create+"fluids/PipeConnection";
        String distance = "(Lnet/minecraft/core/BlockPos;)Z";
        single(mix+"PipeRangeMixin","homelab$pipeRange",distance,false);
        single(connection,"isRenderEntityWithinDistance",distance,true);
        for (String name : new String[]{"spawnParticlesInner","spawnSplashOnRimInner"}) {
            var emitter = single(connection,name,"(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                +"Lnet/neoforged/neoforge/fluids/FluidStack;)V",false);
            requireCall(emitter,connection,"isRenderEntityWithinDistance",distance);
        }
        for (boolean scroll : new boolean[]{true,false}) {
            args = "(L"+catnip+"SpriteShiftEntry;"+(scroll ? "FF" : "");
            var shift = single(catnip+"ShadeSeparatingSuperByteBuffer", scroll ? "shiftUVScrolling" : "shiftUV",
                args+")L"+catnip+"SuperByteBuffer;", false);
            single(mix+"CreatePreparedMeshMixin", scroll ? "homelab$trackScroll" : "homelab$trackShift",
                args+callback+"Returnable;)V", false);
            int returns = 0;
            for (var insn : shift.instructions) if (insn.getOpcode() == Opcodes.ARETURN) returns++;
            if (returns != 1) throw new AssertionError("shift return count");
        }
        System.out.println("PASS packaged Create path, pipe tick, fluid, and sprite handler signatures");
    }

    // Deferring the first two rotations requires a straight-line fluent
    // chain. Reject changes in receiver, axis, sequence or intervening calls.
    private static void checkChain() throws Exception {
        var renderer = new ClassNode();
        new ClassReader("com.simibubi.create.content.logistics.factoryBoard.FactoryPanelRenderer").accept(
            renderer, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        int count = 0;
        String[] axes = {"UP","EAST","UP"};
        for (var method : renderer.methods) if (method.name.equals("renderPath")) {
            for (var insn : method.instructions) {
                if (!(insn instanceof MethodInsnNode call) || !call.name.equals("rotateCentered")) continue;
                if (count >= 3 || !call.owner.equals("net/createmod/catnip/render/SuperByteBuffer") ||
                    !call.desc.equals("(FLnet/minecraft/core/Direction;)Ldev/engine_room/flywheel/lib/transform/Affine;") ||
                    !(call.getPrevious() instanceof FieldInsnNode axis) || !axis.name.equals(axes[count]))
                    throw new AssertionError("Unsupported rotation");
                if (count > 0) {
                    var angle = axis.getPrevious();
                    var cast = angle.getPrevious();
                    if ((angle.getOpcode() != Opcodes.FLOAD && angle.getOpcode() != Opcodes.LDC)
                            || cast.getOpcode() != Opcodes.CHECKCAST
                            || !(cast.getPrevious() instanceof MethodInsnNode previous)
                            || !previous.name.equals("rotateCentered"))
                        throw new AssertionError("Unexpected operation between rotations");
                }
                count++;
            }
        }
        if (count != 3) throw new AssertionError("Expected three centered rotations");
    }

    public static void main(String[] args) throws Exception {
        targets();
        checkChain();
        var expected = buffer();
        var actual = buffer();
        int tests = 0;
        for (int yaw = -2; yaw <= 2; yaw++) for (int pitch = -1; pitch <= 3; pitch++) {
            float y = yaw*turn/2, x = pitch*turn/2;
            for (int step=0; step<128; step++) {
                expected.reset();
                actual.reset();
                if (step % 17 == 0) {
                    expected.translate(.25f, 0f, .5f);
                    actual.translate(.25f, 0f, .5f);
                }
                original(expected, y, x);
                path.apply(actual, y, x, turn);
                float u=(step%16-8)*.5f, v=step/16*.5f, height=(step%7+.125f)/512;
                expected.translate(.75,0,.25).translate(u,height,v);
                actual.translate(.75,0,.25).translate(u,height,v);
                var e=expected.getTransforms().last();
                var a=actual.getTransforms().last();
                if (!a.pose().equals(e.pose()) || !a.normal().equals(e.normal())
                        || a.pose().properties()!=e.pose().properties()) throw new AssertionError("step " + step);
                tests++;
            }
        }
        if (path.hits() != 25*119) throw new AssertionError("hits " + path.hits());
        System.out.println("PASS " + tests + " factory segment matrices, " + path.hits() + " hits");
        for (boolean cache : new boolean[]{false,true,true,false}) {
            long start=System.nanoTime();
            for (int i=0;i<20000;i++) {
                actual.reset();
                if (cache) path.apply(actual, turn/2, turn/2, turn);
                else original(actual, turn/2, turn/2);
            }
            System.out.printf("rotation+reset, cached=%s %.1f ms%n",cache,(System.nanoTime()-start)/1e6);
        }
    }
}
