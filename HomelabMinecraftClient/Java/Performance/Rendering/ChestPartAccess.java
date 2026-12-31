package com.nowcent.homelab.minecraftclient.performance.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ModelPart.class, remap = false)
public interface ChestPartAccess {
    @Accessor("cubes") List<ModelPart.Cube> homelab$chestCubes();
    @Accessor("children") Map<String, ModelPart> homelab$chestChildren();
}
