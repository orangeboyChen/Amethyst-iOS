package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.SectionLights;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = EntityRenderDispatcher.class, remap = false)
abstract class EntityLightMixin {
    @Unique private static final boolean homelab$enabled = SectionLights.enabled()
        && !Boolean.getBoolean("homelab.disableEntityLights");
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$hits, homelab$verified;

    // Only these exact pairs inherit both vanilla brightness getters.
    // Respect mod renderers, transformed worlds and per-frame probe positions.
    @Unique
    private static boolean homelab$standard(Class<?> type, Class<?> renderer) {
        return type == ItemEntity.class && renderer == ItemEntityRenderer.class
            || type == Cow.class && renderer == CowRenderer.class
            || type == Pig.class && renderer == PigRenderer.class
            || type == Chicken.class && renderer == ChickenRenderer.class
            || type == Sheep.class && renderer == SheepRenderer.class;
    }

    @Redirect(method = "getPackedLightCoords", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I"))
    private int homelab$probe(EntityRenderer<Entity> renderer, Entity entity, float partial) {
        if (homelab$enabled && homelab$standard(entity.getClass(), renderer.getClass())
                && RenderSystem.isOnRenderThread() && !ShadersModHelper.isShaderPackInUse()
                && entity.level() instanceof ClientLevel level && level.getClass() == ClientLevel.class
                && level == Minecraft.getInstance().level) {
            var plots = SubLevelContainer.getContainer(level);
            var engine = level.getLightEngine();
            if (plots != null && plots.getLoadedCount() == 0 && engine.getClass() == LevelLightEngine.class) {
                BlockPos pos = BlockPos.containing(entity.getLightProbePosition(partial));
                int light = ((SectionLights.Source)engine).homelab$sample(pos);
                if (light >= 0) {
                    if (entity.isOnFire()) light |= 0xf0;
                    if (homelab$trace) {
                        if ((++homelab$hits & 63) == 1) {
                            int reference = renderer.getPackedLightCoords(entity, partial);
                            if (reference != light)
                                throw new AssertionError("Entity light " + light + " differs from " + reference);
                            homelab$verified++;
                        }
                        if (homelab$hits % 10000 == 0)
                            System.err.println("[LightGrid] entities=" + homelab$hits + " verified=" + homelab$verified);
                    }
                    return light;
                }
            }
        }
        return renderer.getPackedLightCoords(entity, partial);
    }
}
