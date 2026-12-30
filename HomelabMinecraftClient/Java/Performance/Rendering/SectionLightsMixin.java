package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.SectionLights;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.*;
import org.spongepowered.asm.mixin.*;

@Mixin(value = LevelLightEngine.class, remap = false)
abstract class SectionLightsMixin implements SectionLights.Source {
    @Shadow @Final private LightEngine<?,?> blockEngine;
    @Shadow @Final private LightEngine<?,?> skyEngine;
    @Unique private SectionLights homelab$lights;
    @Unique private VisibleLightAccess homelab$sky, homelab$block;

    @Override public int homelab$sample(BlockPos pos) {
        if (homelab$lights == null) {
            if (!(skyEngine instanceof SkyLightEngine) || !(blockEngine instanceof BlockLightEngine)) return -1;
            var sky = ((LightStorageAccess)skyEngine).homelab$storage();
            var block = ((LightStorageAccess)blockEngine).homelab$storage();
            if (sky.getClass() != SkyLightSectionStorage.class || block.getClass() != BlockLightSectionStorage.class)
                return -1;
            homelab$sky = (VisibleLightAccess)sky;
            homelab$block = (VisibleLightAccess)block;
            homelab$lights = new SectionLights();
        }
        return homelab$lights.sample(homelab$sky.homelab$visible(), homelab$block.homelab$visible(), pos);
    }
}
