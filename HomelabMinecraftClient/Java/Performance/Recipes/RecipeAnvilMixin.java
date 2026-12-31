package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.RecipeAnvilMenu;
import mezz.jei.library.plugins.vanilla.anvil.AnvilHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = AnvilHelper.class, remap = false)
abstract class RecipeAnvilMixin {
    @Redirect(method = "getFakeAnvilMenu", at = @At(value = "NEW", target =
        "(ILnet/minecraft/world/entity/player/Inventory;)Lnet/minecraft/world/inventory/AnvilMenu;"),
        require = 1, allow = 1)
    private static AnvilMenu homelab$recipeAnvil(int id, Inventory inventory) {
        return new RecipeAnvilMenu(id, inventory);
    }
}
