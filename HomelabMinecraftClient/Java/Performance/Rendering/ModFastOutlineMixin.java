package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.CollisionSection;
import com.nowcent.homelab.minecraftclient.performance.ModFastOutline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.simibubi.create.foundation.block.BigOutlines", remap = false)
abstract class ModFastOutlineMixin {
    @Shadow static BlockHitResult result;
    @Unique private static final boolean homelab$trace = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$skipped;

    // Operate inside the predicate, after any sublevel ray transform. Only
    // skip proven misses: Create retains candidate ordering, clip and reach.
    @Inject(method = "lambda$pick$0", at = @At("HEAD"), cancellable = true, require = 1)
    private static void homelab$outline(Minecraft client, Vec3 from, Vec3 to, double distance,
                                         BlockPos center, CallbackInfoReturnable<Boolean> ci) {
        ClientLevel level = client.level;
        if (CollisionSection.FIRST == null || level == null || level.getClass() != ClientLevel.class
                || !client.isSameThread() || level.isDebug()) return;
        int x = center.getX(), y = center.getY(), z = center.getZ();
        if (x == Integer.MIN_VALUE || x == Integer.MAX_VALUE || y == Integer.MIN_VALUE
                || y == Integer.MAX_VALUE || z == Integer.MIN_VALUE || z == Integer.MAX_VALUE) return;
        for (int cx = (x-1)>>4; cx <= (x+1)>>4; cx++) {
            for (int cz = (z-1)>>4; cz <= (z+1)>>4; cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                if (chunk == null || chunk.getClass() != LevelChunk.class) return;
                LevelChunkSection[] sections = chunk.getSections();
                for (int cy = (y-1)>>4; cy <= (y+1)>>4; cy++) {
                    int index = chunk.getSectionIndex(cy<<4);
                    if (index < 0 || index >= sections.length) return;
                    LevelChunkSection section = sections[index];
                    if (section.getClass() != LevelChunkSection.class) return;
                    if (section.hasOnlyAir()) continue;
                    if (!((ModFastOutline)section.getStates()).homelab$noOutline(
                            x-(cx<<4), y-(cy<<4), z-(cz<<4))) return;
                }
            }
        }
        if (homelab$trace && ++homelab$skipped % 500 == 0)
            System.err.println("[Create] empty outline probes=" + homelab$skipped);
        // Another sublevel may already have produced a hit in this pick.
        ci.setReturnValue(result != null);
    }
}
