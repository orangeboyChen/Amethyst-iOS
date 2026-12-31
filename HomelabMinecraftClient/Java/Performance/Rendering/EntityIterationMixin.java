package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import java.util.Iterator;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = EntitySection.class, remap = false)
abstract class EntityIterationMixin<T extends EntityAccess> {
    // This loop only calls hasNext/next. Keep the backing list's fail-fast
    // iterator, original box checks, visitor order and early abort. Never
    // expose this mutable iterator through ClassInstanceMultiMap.iterator().
    @Redirect(method = "getEntities(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/AbortableIterationConsumer$Continuation;",
        require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/ClassInstanceMultiMap;iterator()Ljava/util/Iterator;"))
    @SuppressWarnings("unchecked")
    private Iterator<T> homelab$nearbyIterator(ClassInstanceMultiMap<T> entries) {
        if (!HudBatch.enabled || !ClientRenderOptions.entityQueries || entries.getClass() != ClassInstanceMultiMap.class)
            return entries.iterator();
        return ((EntityListAccess<T>)entries).homelab$entries().iterator();
    }
}
