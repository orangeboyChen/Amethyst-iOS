package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nowcent.homelab.minecraftclient.performance.*;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.util.SortedSet;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.services.PlatformBlockAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Pseudo
@Mixin(targets="net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap=false)
abstract class MachineSectionMixin {
    @Shadow private static void renderBlockEntity(PoseStack stack, RenderBuffers buffers,
            Long2ObjectMap<SortedSet<BlockDestructionProgress>> damage, float partial, MultiBufferSource.BufferSource source,
            double x,double y,double z,BlockEntityRenderDispatcher dispatcher,BlockEntity be,
            LocalPlayer player,LocalBooleanRef glow) { throw new AssertionError(); }

    @Redirect(method="renderBlockEntities(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/RenderBuffers;Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;FLnet/minecraft/client/renderer/MultiBufferSource$BufferSource;DDDLnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;Lnet/minecraft/client/player/LocalPlayer;Lcom/llamalad7/mixinextras/sugar/ref/LocalBooleanRef;)V",
        at=@At(value="INVOKE",target="Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;getCulledBlockEntities()[Lnet/minecraft/world/level/block/entity/BlockEntity;"),
        require=1,allow=1)
    private BlockEntity[] homelab$section(RenderSection section,PoseStack stack,RenderBuffers buffers,
            Long2ObjectMap<SortedSet<BlockDestructionProgress>> damage,float partial,MultiBufferSource.BufferSource source,
            double x,double y,double z,BlockEntityRenderDispatcher dispatcher,LocalPlayer player,LocalBooleanRef glow) {
        BlockEntity[] list=section.getCulledBlockEntities();
        if (list==null || list.length<4 || !ClientRenderOptions.machineSections
                || !ClientRenderOptions.residentMeshes || !ClientRenderOptions.rotationPlans
                || !ClientRenderOptions.fastMachines || !ClientRenderOptions.irisLayers
                || !(source instanceof NativePart.MachineBuffers iris) || !damage.isEmpty()
                || !RenderSystem.isOnRenderThread() || MachineSection.current!=null
                || !(dispatcher.level instanceof ClientLevel level) || level.getClass()!=ClientLevel.class
                || level!=Minecraft.getInstance().level || dispatcher.camera==null
                || (stack.last().pose().properties() & Matrix4f.PROPERTY_IDENTITY)==0
                || !CreateMeshState.unit(stack.last().normal())) return list;
        MachineSection batch=new MachineSection(level,iris,dispatcher,x,y,z);
        MachineSection.current=batch;
        try {
            for (BlockEntity be:list) {
                if (!batch.draw(be)) {
                    renderBlockEntity(stack,buffers,damage,partial,source,x,y,z,dispatcher,be,player,glow);
                    batch.endOriginal();
                } else if (glow!=null && PlatformBlockAccess.getInstance().shouldBlockEntityGlow(be,player)) {
                    glow.set(true);
                }
            }
        } finally {
            MachineSection.current=null;
        }
        return null;
    }
}
