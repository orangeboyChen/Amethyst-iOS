package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntitySectionStorage.class, remap = false)
abstract class EntityFastSectionsMixin<T extends EntityAccess> {
    @Shadow @Final private Long2ObjectMap<EntitySection<T>> sections;

    // Small entity queries normally walk every occupied Z and Y section
    // in each X column via an AVL subset. Probe at most eight live keys.
    @Inject(method = "forEachAccessibleNonEmptySection", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$nearby(AABB box, AbortableIterationConsumer<EntitySection<T>> consumer, CallbackInfo ci) {
        if (!HudBatch.enabled) return;
        int x0 = SectionPos.posToSectionCoord(box.minX - 2), x1 = SectionPos.posToSectionCoord(box.maxX + 2);
        int y0 = SectionPos.posToSectionCoord(box.minY - 4), y1 = SectionPos.posToSectionCoord(box.maxY);
        int z0 = SectionPos.posToSectionCoord(box.minZ - 2), z1 = SectionPos.posToSectionCoord(box.maxZ + 2);
        if (x1 - x0 > 1 || y1 - y0 > 1 || z1 - z0 > 1 || x0 > x1 || y0 > y1 || z0 > z1
                || x0 < -2097152 || x1 >= 2097151 || z0 < -2097152 || z1 >= 2097152
                || y0 < -524288 || y1 >= 524288) return;
        ci.cancel();
        // SectionPos packs X, Z, Y in that order. The low fields sort as
        // unsigned values: crossing zero visits section 0 before section -1.
        for (int x = x0; x <= x1; x++) {
            for (int zi = z0; zi <= z1; zi++) {
                int z = z0 < 0 && z1 == 0 ? -1 - zi : zi;
                for (int yi = y0; yi <= y1; yi++) {
                    int y = y0 < 0 && y1 == 0 ? -1 - yi : yi;
                    EntitySection<T> section = sections.get(SectionPos.asLong(x, y, z));
                    if (section != null && !section.isEmpty() && section.getStatus().isAccessible()
                            && consumer.accept(section).shouldAbort()) return;
                }
            }
        }
    }
}
