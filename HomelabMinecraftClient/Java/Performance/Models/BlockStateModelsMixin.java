package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.BlockModelBatch;
import com.nowcent.homelab.minecraftclient.performance.StateLocation;
import net.minecraft.client.renderer.block.BlockModelShaper;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ForkJoinPool;
import java.util.function.BiConsumer;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockStateModelLoader.class, remap = false)
abstract class BlockStateModelsMixin {
    @Shadow @Final private Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> blockStateResources;
    @Shadow @Final private BlockColors blockColors;
    @Shadow @Final private BiConsumer<ModelResourceLocation, UnbakedModel> discoveredModelOutput;
    @Shadow @Final private Object2IntMap<BlockState> modelGroups;
    @Shadow private int nextModelGroup;
    @Unique private UnbakedModel homelab$missing;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void homelab$rememberMissing(Map<?, ?> resources, ProfilerFiller profiler, UnbakedModel missing,
            BlockColors colors, BiConsumer<?, ?> output, CallbackInfo ci) {
        homelab$missing = missing;
    }

    @Redirect(method = "lambda$loadBlockStateDefinitions$2", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/block/BlockModelShaper;stateToModelLocation(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/resources/model/ModelResourceLocation;"),
        require = 1, allow = 1)
    private static ModelResourceLocation homelab$rememberId(ResourceLocation id, BlockState state) {
        var location = BlockModelShaper.stateToModelLocation(id, state);
        if (state.getClass() == BlockState.class) ((StateLocation)state).homelab$record(location);
        return location;
    }

    // Static definitions have already been loaded here. Keep registry traversal
    // and all calls into ModelBakery on the original resource worker.
    @Redirect(method = "loadAllBlockStates", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/core/DefaultedRegistry;iterator()Ljava/util/Iterator;"), require = 1, allow = 1)
    private Iterator<Block> homelab$loadBlocks(DefaultedRegistry<Block> registry) {
        if (ForkJoinPool.getCommonPoolParallelism() < 2 || Boolean.getBoolean("homelab.serialModels"))
            return registry.iterator();
        long start = System.nanoTime();
        var batches = new ArrayList<BlockModelBatch>();
        BlockModelBatch batch = null;
        for (Block block : registry) {
            if (batch == null || batch.full()) {
                batch = new BlockModelBatch(blockStateResources, homelab$missing, blockColors);
                batches.add(batch);
            }
            batch.add(block);
        }
        batches.parallelStream().forEach(BlockModelBatch::load);
        long parsed = System.nanoTime();
        for (var part : batches)
            nextModelGroup = part.publish(discoveredModelOutput, modelGroups, nextModelGroup);
        System.err.println("[HOMELAB] model batches=" + batches.size() + " groups=" + (nextModelGroup - 1)
            + " parseMs=" + (parsed - start) / 1_000_000 + " publishMs=" + (System.nanoTime() - parsed) / 1_000_000);
        return Collections.emptyIterator();
    }
}
