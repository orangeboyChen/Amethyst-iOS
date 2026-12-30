package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntity;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.NativePart;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import com.nowcent.homelab.minecraftclient.performance.SectionLights;
import net.minecraft.world.level.lighting.LevelLightEngine;
import com.nowcent.homelab.minecraftclient.performance.KineticRotation;
import com.nowcent.homelab.minecraftclient.performance.RotationPlan;
import com.nowcent.homelab.minecraftclient.performance.MachineLoad;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.KineticDebugger;
import net.createmod.catnip.animation.AnimationTickHolder;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.motor.CreativeMotorRenderer;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntityRenderer;
import dev.engine_room.flywheel.lib.transform.Affine;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import java.util.IdentityHashMap;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer", remap = false)
abstract class KineticRenderMixin implements NativePart.Machine {
    @Unique private static final boolean homelab$reuse = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableKineticReuse");
    @Unique private static final boolean homelab$profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static final KineticRotation homelab$rotations = new KineticRotation();
    @Unique private static int homelab$hits, homelab$rotated;
    @Unique private static final boolean homelab$nativeShafts = !Boolean.getBoolean("homelab.disableNativeShafts");
    @Unique private static final boolean homelab$instances = !Boolean.getBoolean("homelab.disableInstances");
    @Unique private static SuperByteBuffer homelab$target;
    @Unique private static Direction homelab$direction;
    @Unique private static float homelab$angle;
    @Unique private int homelab$frame;
    @Unique private BlockState homelab$lastState;
    @Unique private SuperByteBuffer homelab$lastMesh;
    @Unique private RenderType homelab$lastLayer;
    @Unique private final IdentityHashMap<BlockState,SuperByteBuffer> homelab$meshes = new IdentityHashMap<>();
    @Unique private final IdentityHashMap<BlockState,RenderType> homelab$layers = new IdentityHashMap<>();
    @Shadow protected abstract RenderType getRenderType(KineticBlockEntity entity, BlockState state);
    @Shadow protected abstract SuperByteBuffer getRotatedModel(KineticBlockEntity entity, BlockState state);

    @Unique private static int homelab$direct, homelab$verified;
    @Unique private static int homelab$planned, homelab$phaseChecks;

    // The first draw per renderer/state/frame must pass through renderSafe.
    // Large gears use a different two-part renderer and never enter this map.
    @Override
    public boolean homelab$drawMachine(BlockEntity be, PoseStack pose, MultiBufferSource buffers) {
        if (!homelab$reuse || !homelab$nativeShafts || !homelab$instances || homelab$target != null
                || homelab$frame != MachineLoad.frameId() || !RenderSystem.isOnRenderThread()
                || !(buffers instanceof MultiBufferSource.BufferSource)
                || be.isRemoved() || !(be.getLevel() instanceof ClientLevel level)
                || level.getClass() != ClientLevel.class || level != Minecraft.getInstance().level) return false;
        Class<?> type = getClass();
        if (type == CreativeMotorRenderer.class ? be.getClass() != CreativeMotorBlockEntity.class
                : type != BracketedKineticBlockEntityRenderer.class || be.getClass() != BracketedKineticBlockEntity.class)
            return false;
        BlockState state = be.getBlockState();
        boolean last = state == homelab$lastState;
        var mesh = last ? homelab$lastMesh : homelab$meshes.get(state);
        if (!(mesh instanceof NativePart.Spindle spindle) || ShadersModHelper.isShaderPackInUse()
                || VisualizationManager.supportsVisualization(level) || KineticDebugger.isActive()
                || ((KineticStressAccess)((KineticEffectsAccess)be).homelab$effects()).homelab$stress() != 0)
            return false;
        var plots = SubLevelContainer.getContainer(level);
        if (plots == null || plots.getLoadedCount() != 0) return false;
        var pos = be.getBlockPos();
        // Use the dispatcher's validated block state, retaining dynamic emission
        // and sky/block light. Transformed worlds need the mod's own correction.
        int light = -1;
        if (ClientRenderOptions.driveLight && SectionLights.enabled()) {
            var engine = level.getLightEngine();
            if (engine.getClass() == LevelLightEngine.class) {
                light = ((SectionLights.Source)engine).homelab$sample(pos);
                if (light >= 0) {
                    if (state.emissiveRendering(level, pos)) light = 0xf000f0;
                    else {
                        int emission = state.getLightEmission(level, pos);
                        if (emission > ((light >>> 4) & 15)) light = (light & 0xf00000) | (emission << 4);
                    }
                }
            }
        }
        if (light < 0) light = LevelRenderer.getLightColor(level, state, pos);
        if (homelab$profile && (homelab$direct & 63) == 0) {
            if (light != LevelRenderer.getLightColor(level, pos)) throw new AssertionError("Kinetic light mismatch");
            homelab$verified++;
        }
        var entity = (KineticBlockEntity)be;
        var plan = ClientRenderOptions.rotationPlans
            ? ((RotationPlan.Source)entity).homelab$rotationPlan(state, pos) : null;
        var axis = plan != null ? plan.axis : KineticBlockEntityRenderer.getRotationAxisOf(entity);
        float offset = plan != null ? plan.offset
            : KineticBlockEntityRenderer.getRotationOffsetForPosition(entity, pos, axis);
        if (homelab$profile && plan != null) {
            if ((homelab$planned & 127) == 0) {
                if (axis != KineticBlockEntityRenderer.getRotationAxisOf(entity)
                        || offset != KineticBlockEntityRenderer.getRotationOffsetForPosition(entity, pos, axis))
                    throw new AssertionError("Kinetic rotation plan mismatch");
                homelab$phaseChecks++;
            }
            if (++homelab$planned % 10000 == 0)
                System.err.println("[Create] planned=" + homelab$planned + " checked=" + homelab$phaseChecks);
        }
        var layer = last ? homelab$lastLayer : homelab$layers.get(state);
        var consumer = ClientRenderOptions.irisLayers && buffers instanceof NativePart.MachineBuffers source
            ? source.homelab$openLayer(layer) : null;
        if (consumer == null) consumer = buffers.getBuffer(layer);
        if (!spindle.homelab$instance(pose, consumer, light, axis.ordinal(),
                AnimationTickHolder.getRenderTime(level), entity.getSpeed(), offset)) return false;
        var section = com.nowcent.homelab.minecraftclient.performance.MachineSection.current;
        if (section != null && plan != null) section.learn(be, this, layer, consumer);
        if (homelab$profile && (++homelab$direct == 1 || homelab$direct % 10000 == 0))
            System.err.println("[Create] direct=" + homelab$direct + " verified=" + homelab$verified);
        return true;
    }

    // Enter only after Create has declined Flywheel visualization. These two
    // renderers select their layer (seed 42, EMPTY data) and mesh by state.
    // Each instance still runs Create's live lighting, animation and tint.
    @Inject(method = "renderSafe(Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
        at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/kinetics/base/KineticBlockEntityRenderer;getRenderedBlockState(Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;)Lnet/minecraft/world/level/block/state/BlockState;"),
        cancellable = true, require = 1, allow = 1)
    private void homelab$instance(KineticBlockEntity entity, float partial, PoseStack pose,
                                   MultiBufferSource buffers, int light, int overlay, CallbackInfo ci) {
        Class<?> type = getClass();
        if (!homelab$reuse || (type != CreativeMotorRenderer.class && type != BracketedKineticBlockEntityRenderer.class)
                || !RenderSystem.isOnRenderThread() || ShadersModHelper.isShaderPackInUse()
                || entity.getLevel() == null || entity.getLevel() != Minecraft.getInstance().level) return;
        int frame = MachineLoad.frameId();
        if (frame != homelab$frame) {
            homelab$lastState = null;
            homelab$lastMesh = null;
            homelab$lastLayer = null;
            homelab$meshes.clear();
            homelab$layers.clear();
            homelab$frame = frame;
        }
        BlockState state = entity.getBlockState();
        boolean repeated = state == homelab$lastState;
        SuperByteBuffer mesh = repeated ? homelab$lastMesh : homelab$meshes.get(state);
        RenderType layer;
        if (mesh == null) {
            layer = getRenderType(entity, state);
            mesh = getRotatedModel(entity, state);
            if (mesh.getClass() == ShadeSeparatingSuperByteBuffer.class) {
                homelab$layers.put(state, layer);
                homelab$meshes.put(state, mesh);
            }
        } else {
            layer = repeated ? homelab$lastLayer : homelab$layers.get(state);
            if (homelab$profile) homelab$hits++;
        }
        if (!repeated && mesh.getClass() == ShadeSeparatingSuperByteBuffer.class) {
            homelab$lastState = state;
            homelab$lastMesh = mesh;
            homelab$lastLayer = layer;
        }
        var consumer = buffers.getBuffer(layer);
        if (!homelab$nativeShafts || homelab$target != null || !(mesh instanceof NativePart.Spindle spindle)) {
            KineticBlockEntityRenderer.renderRotatingBuffer(entity, mesh, pose, consumer, light);
        } else {
            // Only the plain, white, unmodified mesh can be instanced. Debug
            // and stress effects must run Create's original color transform.
            if (homelab$instances && !KineticDebugger.isActive()
                    && ((KineticStressAccess)((KineticEffectsAccess)entity).homelab$effects()).homelab$stress() == 0) {
                var axis = KineticBlockEntityRenderer.getRotationAxisOf(entity);
                float time = AnimationTickHolder.getRenderTime(entity.getLevel());
                float offset = KineticBlockEntityRenderer.getRotationOffsetForPosition(entity, entity.getBlockPos(), axis);
                if (spindle.homelab$instance(pose, consumer, light, axis.ordinal(), time, entity.getSpeed(), offset)) {
                    ci.cancel();
                    return;
                }
            }
            // Preserve Create's animation clock, stress/debug colors and light.
            // Only the centered rotation may be deferred to this one draw.
            homelab$target = mesh;
            Direction direction;
            float angle;
            try {
                KineticBlockEntityRenderer.standardKineticRotationTransform(mesh, entity, light);
                direction = homelab$direction;
                angle = homelab$angle;
            } finally {
                homelab$target = null;
                homelab$direction = null;
            }
            if (direction == null || !spindle.homelab$submit(pose, consumer, direction.getAxis().ordinal(), angle)) {
                if (direction != null) mesh.rotateCentered(angle, direction);
                mesh.renderInto(pose, consumer);
            }
        }
        ci.cancel();
    }

    @Redirect(method = "kineticRotationTransform", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/createmod/catnip/render/SuperByteBuffer;rotateCentered(FLnet/minecraft/core/Direction;)Ldev/engine_room/flywheel/lib/transform/Affine;"))
    private static Affine<?> homelab$rotate(SuperByteBuffer mesh, float angle, Direction direction) {
        if (!homelab$reuse || mesh.getClass() != ShadeSeparatingSuperByteBuffer.class
                || !RenderSystem.isOnRenderThread()) return mesh.rotateCentered(angle, direction);
        var pose = ((KineticPoseAccess)mesh).homelab$transforms().last();
        if (mesh == homelab$target && direction.getAxisDirection() == Direction.AxisDirection.POSITIVE
                && Math.abs(angle) <= 6.284f && homelab$rotations.identity(pose.pose(), pose.normal())) {
            homelab$direction = direction;
            homelab$angle = angle;
            return mesh;
        }
        int slot = homelab$rotations.lookup(pose.pose(), pose.normal(), angle, direction.ordinal());
        if (slot == KineticRotation.HIT) {
            if (homelab$profile && ++homelab$rotated % 10000 == 0)
                System.err.println("[Create] rotation reuse=" + homelab$rotated + " meshes=" + homelab$hits);
            return mesh;
        }
        var result = mesh.rotateCentered(angle, direction);
        if (slot >= 0) homelab$rotations.store(slot, pose.pose(), pose.normal(), angle, direction.ordinal());
        return result;
    }
}
