package com.nowcent.homelab.minecraftclient.performance;

import com.nowcent.homelab.minecraftclient.performance.mixin.BlockModelAccess;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// One isolated vanilla loader per contiguous range of blocks. The parser
// context, group counter and output are all mutable and must stay task-local.
public final class BlockModelBatch {
    private final List<Block> blocks = new ArrayList<>();
    private final List<ModelResourceLocation> ids = new ArrayList<>();
    private final List<UnbakedModel> models = new ArrayList<>();
    private final BlockStateModelLoader loader;
    private int states;

    public BlockModelBatch(Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> resources,
                           UnbakedModel missing, BlockColors colors) {
        loader = new BlockStateModelLoader(resources, InactiveProfiler.INSTANCE, missing, colors,
            (id, model) -> { ids.add(id); models.add(model); });
    }

    public boolean full() { return states >= 1024 || blocks.size() >= 128; }

    public void add(Block block) {
        blocks.add(block);
        states += block.getStateDefinition().getPossibleStates().size();
    }

    public void load() {
        var access = (BlockModelAccess)loader;
        for (Block block : blocks) {
            access.homelab$loadDefinition(block.builtInRegistryHolder().key().location(), block.getStateDefinition());
        }
        if (models.size() != states) throw new IllegalStateException("Incomplete block model batch");
    }

    public int publish(BiConsumer<ModelResourceLocation, UnbakedModel> output,
                       Object2IntMap<BlockState> groups, int next) {
        for (int i = 0; i < ids.size(); i++) output.accept(ids.get(i), models.get(i));
        // Zero is the global invisible group. Positive IDs are local to this
        // loader and start at one. The singleton default remains absent.
        for (var entry : loader.getModelGroups().object2IntEntrySet()) {
            int id = entry.getIntValue();
            groups.put(entry.getKey(), id == 0 ? 0 : next + id - 1);
        }
        return next + ((BlockModelAccess)loader).homelab$nextGroup() - 1;
    }
}
