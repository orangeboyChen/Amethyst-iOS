package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.QuadCache;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.resources.ResourceLocation;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.block.model.MultiVariant;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ModelBakery.class, remap = false)
abstract class ModelBakeryMixin {
    @Shadow @Final private Map<ModelResourceLocation, BakedModel> bakedTopLevelModels;

    @Unique
    private static boolean homelab$standard(MultiPart model) {
        for (Selector selector : model.getSelectors()) {
            if (selector.getClass() != Selector.class) return false;
            MultiVariant variants = selector.getVariant();
            if (variants.getClass() != MultiVariant.class || variants.getVariants().size() != 1
                    || variants.getVariants().get(0).getClass() != Variant.class) return false;
        }
        return true;
    }

    @Shadow @Final private Map<ResourceLocation, UnbakedModel> unbakedCache;
    @Unique private IdentityHashMap<UnbakedModel, Boolean> homelab$loaded = new IdentityHashMap<>();

    // The same multipart object can be registered under hundreds of IDs.
    // Its dependencies are loaded synchronously before the next registration.
    // Keep all ID registrations, and restrict reuse to the constructor.
    @Redirect(method = "registerModelAndLoadDependencies", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/resources/model/UnbakedModel;getDependencies()Ljava/util/Collection;"),
        require = 1, allow = 1)
    private Collection<ResourceLocation> homelab$dependencies(UnbakedModel model) {
        if (homelab$loaded != null && model.getClass() == MultiPart.class) {
            Boolean standard = homelab$loaded.get(model);
            if (standard == Boolean.TRUE) return List.of();
            if (standard == null) homelab$loaded.put(model, homelab$standard((MultiPart)model));
        }
        return model.getDependencies();
    }

    @Unique
    private boolean homelab$hasPlainParents(MultiPart model) {
        for (Selector selector : model.getSelectors()) {
            var variant = selector.getVariant().getVariants().get(0);
            var source = unbakedCache.get(variant.getModelLocation());
            if (source == null || source.getClass() != BlockModel.class) return false;
            var block = (BlockModel)source;
            if (block.customData.hasCustomGeometry() || !block.getOverrides().isEmpty()) return false;
        }
        return true;
    }

    // Parent resolution may invoke custom geometry hooks. Only skip duplicates
    // after the first resolution confirms that all referenced models are plain.
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target =
        "Ljava/util/Collection;forEach(Ljava/util/function/Consumer;)V"), require = 1, allow = 1)
    private void homelab$resolveOnce(Collection<UnbakedModel> models, Consumer<UnbakedModel> resolve) {
        var loaded = homelab$loaded;
        homelab$loaded = null;
        var resolved = new IdentityHashMap<UnbakedModel, Boolean>();
        int reused = 0;
        for (var model : models) {
            if (loaded.get(model) != Boolean.TRUE) {
                resolve.accept(model);
                continue;
            }
            Boolean plain = resolved.get(model);
            if (plain == Boolean.TRUE) {
                reused++;
                continue;
            }
            resolve.accept(model);
            if (plain == null) resolved.put(model, homelab$hasPlainParents((MultiPart)model));
        }
        System.err.println("[HOMELAB] reused multipart parents=" + reused);
    }

    // Vanilla shares one MultiPart across block states. The underlying single
    // variants are already cached by ModelBakerImpl. Keep a separate wrapper,
    // constructor hooks and selectorCache per state, and never cross reloads.
    @Redirect(method = "bakeModels", at = @At(value = "INVOKE", target =
        "Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"), require = 1)
    private void homelab$bakeParts(Map<ModelResourceLocation, UnbakedModel> models,
                                 BiConsumer<ModelResourceLocation, UnbakedModel> bake) {
        QuadCache.begin();
        boolean complete = false;
        try {
            long start = System.nanoTime();
            var first = new IdentityHashMap<UnbakedModel, MultipartSelectors>();
            int reused = 0;
            for (var entry : models.entrySet()) {
                var id = entry.getKey();
                var model = entry.getValue();
                if (model != null && model.getClass() == MultiPart.class) {
                    var parts = first.get(model);
                    if (parts != null) {
                        bakedTopLevelModels.put(id, new MultiPartBakedModel(new ArrayList<>(parts.homelab$selectors())));
                        reused++;
                        continue;
                    }
                    if (!first.containsKey(model) && homelab$standard((MultiPart) model)) {
                        bake.accept(id, model);
                        var result = bakedTopLevelModels.get(id);
                        if (result != null && result.getClass() == MultiPartBakedModel.class)
                            first.put(model, (MultipartSelectors) result);
                        continue;
                    }
                    first.put(model, null);
                }
                bake.accept(id, model);
            }
            System.err.println("[HOMELAB] multipart reused=" + reused + " models=" + models.size()
                + " bakeMs=" + (System.nanoTime() - start) / 1_000_000);
            complete = true;
        } finally {
            QuadCache.end(complete);
        }
    }
}
