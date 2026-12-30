package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.google.common.collect.AbstractIterator;
import com.nowcent.homelab.minecraftclient.performance.CollisionSection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Cursor3D;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockCollisions.class, remap = false)
abstract class ParticleCollisionMixin<T> extends AbstractIterator<T> {
    @Shadow @Final private CollisionContext context;
    @Shadow @Final private CollisionGetter collisionGetter;
    @Shadow @Final private Cursor3D cursor;
    @Shadow @Final private boolean onlySuffocatingBlocks;
    @Unique private static final boolean homelab$profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$queries, homelab$cleared, homelab$entities, homelab$skipped;
    @Unique private static int homelab$player, homelab$suffocation;
    @Unique private static final boolean homelab$scanPlayer = !Boolean.getBoolean("homelab.disablePlayerScan");

    // Advance only across proven empty cells. Vanilla still evaluates the
    // first candidate and any modded shapes. Re-scan live storage after each
    // yielded result because the world can change while the iterator is idle.
    @Inject(method = "computeNext", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$scan(CallbackInfoReturnable<T> ci) {
        if (collisionGetter.getClass() != ClientLevel.class
                || CollisionSection.FIRST == null || !Minecraft.getInstance().isSameThread()) return;
        boolean particle = context == CollisionContext.empty();
        var entity = context instanceof EntityCollisionContext e ? e.getEntity() : null;
        boolean player = homelab$scanPlayer && entity != null && entity.getClass() == LocalPlayer.class
            && entity == Minecraft.getInstance().player && entity.level() == collisionGetter;
        if (onlySuffocatingBlocks && !player) return;
        if (!particle && !player && !(entity instanceof ItemEntity || entity instanceof Mob)) return;
        ClientLevel level = (ClientLevel)collisionGetter;
        if (level.isDebug()) return;
        CollisionCursor c = (CollisionCursor)cursor;
        int w = c.homelab$width(), h = c.homelab$height(), d = c.homelab$depth();
        if (w < 3 || h < 3 || d < 3 || w > 8 || h > 8 || d > 8) return;
        int x = c.homelab$x(), y = c.homelab$y(), z = c.homelab$z();
        int start = c.homelab$index(), end = w*h*d, first = end;
        for (int cz = z>>4; cz <= (z+d-1)>>4; cz++) {
            for (int cx = x>>4; cx <= (x+w-1)>>4; cx++) {
                BlockGetter getter = level.getChunkForCollisions(cx, cz);
                if (getter == null || getter.getClass() != LevelChunk.class) return;
                LevelChunk chunk = (LevelChunk)getter;
                LevelChunkSection[] sections = chunk.getSections();
                for (int cy = y>>4; cy <= (y+h-1)>>4; cy++) {
                    int index = chunk.getSectionIndex(cy<<4);
                    if (index < 0 || index >= sections.length) return;
                    LevelChunkSection section = sections[index];
                    if (section.getClass() != LevelChunkSection.class) return;
                    if (section.hasOnlyAir()) continue;
                    int pos = ((CollisionSection)section.getStates()).homelab$first(
                        x-(cx<<4), y-(cy<<4), z-(cz<<4), w,h,d,start,onlySuffocatingBlocks);
                    if (pos < start) return;
                    first = Math.min(first, pos);
                }
            }
        }
        if (homelab$profile) {
            if (!particle) homelab$entities++;
            if (player) homelab$player++;
            if (onlySuffocatingBlocks) homelab$suffocation++;
            if (first == end) homelab$cleared++;
            homelab$skipped += first-start;
            if (++homelab$queries % 10000 == 0)
                System.err.println("[Collision] scans=" + homelab$queries + " entities=" + homelab$entities
                    + " player=" + homelab$player + " suffocation=" + homelab$suffocation
                    + " clear=" + homelab$cleared + " skipped=" + homelab$skipped);
        }
        if (first == end) ci.setReturnValue(endOfData());
        else if (first > start) c.homelab$index(first);
    }
}
