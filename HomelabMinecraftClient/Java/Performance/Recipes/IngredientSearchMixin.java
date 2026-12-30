package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.IngredientIndex;
import mezz.jei.api.search.ISearchStorageBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Leave third-party search providers alone. Only replace JEI's default builder.
@Mixin(targets = "mezz.jei.common.search.LuceneSearchStorageBuilder$1", remap = false)
abstract class IngredientSearchMixin {
    @Inject(method = "create()Lmezz/jei/api/search/ISearchStorageBuilder;", at = @At("HEAD"),
            cancellable = true, require = 1)
    private <T> void homelab$search(CallbackInfoReturnable<ISearchStorageBuilder<T>> result) {
        ISearchStorageBuilder<T> index = IngredientIndex.builder();
        if (index != null) result.setReturnValue(index);
    }
}
