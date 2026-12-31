package com.nowcent.homelab.minecraftclient.performance;

import com.mojang.blaze3d.vertex.*;
import com.nowcent.homelab.minecraftclient.performance.mixin.KineticEffectsAccess;
import com.nowcent.homelab.minecraftclient.performance.mixin.KineticStressAccess;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntity;
import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Only live for one Sodium section on the render thread. Learn a template
// from a successful dispatcher draw, never from a guessed renderer or a
// previous frame. Non-machine draws break the sequence.
public final class MachineSection {
    private static final boolean profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static int submitted, checked;
    public static MachineSection current;
    private final IdentityHashMap<BlockState, Pattern> patterns = new IdentityHashMap<>();
    private final ClientLevel level;
    private final NativePart.MachineBuffers source;
    private final BlockEntityRenderDispatcher dispatcher;
    private final double x, y, z;
    private final SectionLights.Source lights;
    private BlockEntity expected;
    private Pattern pending;
    private RenderType active;
    private VertexConsumer buffer;

    private static final class Pattern {
        BlockEntityRenderer<?> renderer;
        Class<?> type;
        RenderType layer;
        int[] vertices;
        Integer resident;
        float[] state;
        float clock;
    }

    public MachineSection(ClientLevel level, NativePart.MachineBuffers source,
                          BlockEntityRenderDispatcher dispatcher, double x, double y, double z) {
        this.level=level;
        this.source=source;
        this.dispatcher=dispatcher;
        this.x=x; this.y=y; this.z=z;
        var engine = level.getLightEngine();
        this.lights = ClientRenderOptions.driveLight && SectionLights.enabled()
                && engine.getClass() == net.minecraft.world.level.lighting.LevelLightEngine.class
            ? (SectionLights.Source)engine : null;
    }

    public void capture(int[] data, Integer token, float[] state, float time) {
        if (expected == null || token == null) return;
        Pattern p = new Pattern();
        p.vertices=data;
        p.resident=token;
        p.state=Arrays.copyOf(state,37+(int)state[36]);
        p.clock=time;
        pending=p;
    }

    public void learn(BlockEntity entity, Object renderer, RenderType layer, VertexConsumer consumer) {
        Pattern p = pending;
        if (p == null || entity != expected || source.homelab$openLayer(layer) != consumer) return;
        var pos=entity.getBlockPos();
        float[] m=p.state;
        if (m[12] != (float)(pos.getX()-x) || m[13] != (float)(pos.getY()-y)
                || m[14] != (float)(pos.getZ()-z)) return;
        p.type=entity.getClass();
        p.renderer=(BlockEntityRenderer<?>)renderer;
        p.layer=layer;
        patterns.put(entity.getBlockState(),p);
        active=layer;
        buffer=consumer;
        expected=null;
    }

    public void endOriginal() {
        if (expected != null) patterns.clear();
        expected=null;
        pending=null;
    }

    // No other renderer can flush or replace the current layer between
    // adjacent draws. Every fallback drops the borrowed consumer first.
    public boolean draw(BlockEntity be) {
        Class<?> type=be.getClass();
        if (type == CreativeMotorBlockEntity.class || type == BracketedKineticBlockEntity.class) {
            BlockState state=be.getBlockState();
            Pattern p=patterns.get(state);
            if (p!=null && p.type==type && be.getLevel()==level && !be.isRemoved()
                    && dispatcher.getRenderer(be)==p.renderer && be.getType().isValid(state)
                    && ((KineticStressAccess)((KineticEffectsAccess)be).homelab$effects()).homelab$stress()==0
                    && render(be,state,p)) return true;
            expected=be;
        } else {
            patterns.clear();
        }
        buffer=null;
        active=null;
        return false;
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    private boolean render(BlockEntity be, BlockState state, Pattern p) {
        if (!((BlockEntityRenderer)p.renderer).shouldRender(be,dispatcher.camera.getPosition())) return false;
        var pos=be.getBlockPos();
        var plan=((RotationPlan.Source)be).homelab$rotationPlan(state,pos);
        if (plan==null) return false;
        int light=lights==null ? -1 : lights.homelab$sample(pos);
        if (light<0) light=LevelRenderer.getLightColor(level,state,pos);
        else if (state.emissiveRendering(level,pos)) light=0xf000f0;
        else {
            int emission=state.getLightEmission(level,pos);
            if (emission>((light>>>4)&15)) light=(light&0xf00000)|(emission<<4);
        }
        if (active!=p.layer) {
            active=p.layer;
            buffer=source.homelab$openLayer(active);
            if (buffer==null || buffer.getClass()!=BufferBuilder.class) return false;
        }
        float[] m=p.state;
        m[12]=(float)(pos.getX()-x);
        m[13]=(float)(pos.getY()-y);
        m[14]=(float)(pos.getZ()-z);
        if (profile && (submitted & 127)==0) {
            if (light!=LevelRenderer.getLightColor(level,pos) || source.homelab$openLayer(active)!=buffer
                    || p.clock!=net.createmod.catnip.animation.AnimationTickHolder.getRenderTime(level))
                throw new AssertionError("Machine section diverged");
            checked++;
        }
        if (!MetalGeometry.instance(buffer,p.vertices,p.resident,m,light,plan.axis.ordinal(),
                p.clock,((KineticBlockEntity)be).getSpeed(),plan.offset)) return false;
        if (profile && ++submitted%10000==0)
            System.err.println("[Create] section draws="+submitted+" checked="+checked);
        return true;
    }
}
