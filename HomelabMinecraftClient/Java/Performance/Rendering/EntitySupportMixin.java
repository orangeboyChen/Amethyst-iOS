package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.CollisionSection;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import java.util.List;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, remap = false)
abstract class EntitySupportMixin {
    @Unique private static int homelab$directMoves, homelab$checkedMoves;

    // move() immediately calls noneMatch on this stream. Share the exact
    // deflated box on the invocation stack, including on recursive moves.
    // No stream or state escapes this pair of calls.
    @Redirect(method = "move", require = 1, allow = 1, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/Level;getBlockStatesIfLoaded(Lnet/minecraft/world/phys/AABB;)Ljava/util/stream/Stream;"))
    private Stream<BlockState> homelab$movementCells(Level world, AABB box,
            @Share("movementBox") LocalRef<AABB> bounds) {
        Entity self = (Entity)(Object)this;
        if (ClientRenderOptions.entityQueries && HudBatch.enabled && world.getClass() == ClientLevel.class
                && (self.getClass() == ItemEntity.class || self instanceof Mob)
                && world == self.level() && box.minX >= -3e7 && box.maxX <= 3e7
                && box.minY >= -3e7 && box.maxY <= 3e7 && box.minZ >= -3e7 && box.maxZ <= 3e7
                && box.maxX-box.minX <= 2 && box.maxY-box.minY <= 3
                && box.maxZ-box.minZ <= 2 && Minecraft.getInstance().isSameThread()) {
            bounds.set(box);
            return null;
        }
        return world.getBlockStatesIfLoaded(box);
    }

    @Redirect(method = "move", require = 1, allow = 1, at = @At(value = "INVOKE", target =
        "Ljava/util/stream/Stream;noneMatch(Ljava/util/function/Predicate;)Z"))
    private boolean homelab$movementFire(Stream<BlockState> cells, Predicate<BlockState> fire,
            @Share("movementBox") LocalRef<AABB> bounds) {
        if (cells != null) return cells.noneMatch(fire);
        Level world = ((Entity)(Object)this).level();
        AABB box = bounds.get();
        boolean clear = homelab$noneMatch(world, box, fire);
        if (homelab$traceDry) {
            if ((homelab$directMoves & 63) == 0) {
                if (clear != world.getBlockStatesIfLoaded(box).noneMatch(fire))
                    throw new AssertionError("Movement fire scan mismatch");
                homelab$checkedMoves++;
            }
            if (++homelab$directMoves % 1000 == 0)
                System.err.println("[Collision] move probes=" + homelab$directMoves + " checked=" + homelab$checkedMoves);
        }
        return clear;
    }

    // LevelReader checks the whole range first. BlockPos.betweenClosedStream
    // visits X first and includes the maximum cell on every axis.
    @Unique
    private static boolean homelab$noneMatch(Level world, AABB box, Predicate<BlockState> fire) {
        int x0 = Mth.floor(box.minX), x1 = Mth.floor(box.maxX);
        int y0 = Mth.floor(box.minY), y1 = Mth.floor(box.maxY);
        int z0 = Mth.floor(box.minZ), z1 = Mth.floor(box.maxZ);
        if (!world.hasChunksAt(x0, y0, z0, x1, y1, z1)) return true;
        var pos = new BlockPos.MutableBlockPos();
        for (int z = z0; z <= z1; z++)
            for (int y = y0; y <= y1; y++)
                for (int x = x0; x <= x1; x++)
                    if (fire.test(world.getBlockState(pos.set(x,y,z)))) return false;
        return true;
    }

    @Shadow public Optional<BlockPos> mainSupportingBlockPos;
    @Shadow private boolean onGroundNoBlocks;

    @Unique private static final boolean homelab$dryScan = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableDryScan");
    @Unique private static final boolean homelab$traceDry = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$dryItems, homelab$dryMobs, homelab$dryNative;
    @Unique private byte homelab$dryType;

    @Unique private static final boolean homelab$floorScan = CollisionSection.FLOOR != null
        && !Boolean.getBoolean("homelab.disableItemFloor");
    @Unique private static int homelab$floorHits, homelab$verified;
    @Unique private int homelab$floorBackoff;
    @Unique private static int homelab$contacts;

    // Intercept only the block-shape calculation. Entity collisions have
    // already been collected. Keep Entity.move, gravity, fluid and mod ticks,
    // support selection and the outer sublevel collision correction intact.
    @Redirect(method = "collide", require = 1, allow = 1, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 homelab$floor(Entity entity, Vec3 delta, AABB box, Level world, List<VoxelShape> shapes) {
        if (!homelab$floorScan || entity.getClass() != ItemEntity.class
                || world.getClass() != ClientLevel.class || !shapes.isEmpty() || !entity.onGround()
                || world != entity.level() || box != entity.getBoundingBox()
                || !(delta.y < 0 && delta.y >= -.5 && Math.abs(delta.x) < 1e-7 && Math.abs(delta.z) < 1e-7)
                || box.maxY-box.minY != .25
                || box.maxX-box.minX != .25 || box.maxZ-box.minZ != .25)
            return Entity.collideBoundingBox(entity,delta,box,world,shapes);
        boolean contact = ClientRenderOptions.contacts && CollisionSection.CONTACT != null && delta.y < -1e-7;
        if (!contact && box.minY != (int)box.minY)
            return Entity.collideBoundingBox(entity,delta,box,world,shapes);
        // Only back off on a miss. Never reuse a positive result, since
        // a player can remove the supporting block between any two ticks.
        if (homelab$floorBackoff > 0) {
            homelab$floorBackoff--;
        } else if (homelab$supported(entity,delta,box,world,contact)) {
            if (homelab$traceDry) {
                if (contact && box.minY != (int)box.minY && ++homelab$contacts % 500 == 0)
                    System.err.println("[Collision] fractional contacts=" + homelab$contacts);
                if ((++homelab$floorHits & 63) == 1) {
                    Vec3 v = Entity.collideBoundingBox(entity,delta,box,world,shapes);
                    if (v.x != 0 || v.y != 0 || v.z != 0)
                        throw new AssertionError("Floor disagrees with engine: " + v);
                    homelab$verified++;
                    return v;
                }
                if (homelab$floorHits % 2000 == 0)
                    System.err.println("[Collision] floor=" + homelab$floorHits + " verified=" + homelab$verified);
            }
            return Vec3.ZERO;
        } else {
            homelab$floorBackoff = 8;
        }
        return Entity.collideBoundingBox(entity,delta,box,world,shapes);
    }

    @Unique
    private static boolean homelab$supported(Entity entity, Vec3 delta, AABB box, Level world, boolean contact) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world || !mc.isSameThread() || world.isDebug()) return false;
        AABB swept = box.expandTowards(delta);
        if (world.getWorldBorder().isInsideCloseToBorder(entity,swept)) return false;
        int x = Mth.floor(swept.minX-1e-7)-1, z = Mth.floor(swept.minZ-1e-7)-1;
        int w = Mth.floor(swept.maxX+1e-7)+2-x, d = Mth.floor(swept.maxZ+1e-7)+2-z;
        int y = contact ? Mth.floor(swept.minY-1e-7)-1 : (int)box.minY-2;
        int h = contact ? Mth.floor(swept.maxY+1e-7)+2-y : 4;
        boolean supported = false;
        for (int cz=z>>4; cz<=(z+d-1)>>4; cz++) {
            for (int cx=x>>4; cx<=(x+w-1)>>4; cx++) {
                var getter = world.getChunkForCollisions(cx,cz);
                if (!(getter instanceof LevelChunk chunk) || chunk.getClass()!=LevelChunk.class
                        || chunk.getLevel()!=world || chunk.getPos().x!=cx || chunk.getPos().z!=cz) return false;
                for (int cy=y>>4; cy<=(y+h-1)>>4; cy++) {
                    int index = chunk.getSectionIndex(cy<<4);
                    if (index<0 || index>=chunk.getSections().length) return false;
                    LevelChunkSection section = chunk.getSection(index);
                    if (section.getClass()!=LevelChunkSection.class) return false;
                    if (section.hasOnlyAir()) {
                        if (!contact && cy == (y+1)>>4) return false;
                    } else if (contact) {
                        int result = ((CollisionSection)section.getStates()).homelab$contact(
                            x-(cx<<4),y-(cy<<4),z-(cz<<4),w,h,d,
                            box.minX-(cx<<4),box.minY-(cy<<4),box.minZ-(cz<<4));
                        if (result < 0) return false;
                        supported |= result == 1;
                    } else if (!((CollisionSection)section.getStates()).homelab$floor(
                            x-(cx<<4),y-(cy<<4),z-(cz<<4),w,d)) return false;
                }
            }
        }
        return !contact || supported;
    }

    @Unique private static int homelab$eyeSkips;

    // At this point baseTick has already copied wasEyeInWater, cleared the
    // previous tag set and reset NeoForge's eye fluid. Check a live eye cell:
    // eye height need not fall inside the body volume (e.g. swimming poses).
    @Inject(method = "updateFluidOnEyes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyeY()D", ordinal = 0),
            cancellable = true, require = 1, allow = 1)
    private void homelab$emptyEyeCell(CallbackInfo ci) {
        if (!ClientRenderOptions.dryEyes || homelab$dryType <= 0) return;
        Entity entity = (Entity)(Object)this;
        if (entity.isPassenger() || !(entity.level() instanceof ClientLevel level)
                || level.getClass() != ClientLevel.class || level.isDebug()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || !mc.isSameThread()) return;
        var container = SubLevelContainer.getContainer(level);
        if (container == null || container.getLoadedCount() != 0) return;
        BlockPos pos = BlockPos.containing(entity.getX(),entity.getEyeY(),entity.getZ());
        if (level.getFluidState(pos) != Fluids.EMPTY.defaultFluidState()) return;
        if (homelab$traceDry && ++homelab$eyeSkips % 10000 == 0)
            System.err.println("[Collision] dry eyes=" + homelab$eyeSkips);
        ci.cancel();
    }

    @Unique private CollisionSection.DryFootprint homelab$footprint;
    @Unique private static int homelab$fluidHits, homelab$fluidChecks;
    @Shadow protected boolean wasTouchingWater;

    // Vanilla and NeoForge have already cleared both fluid-height maps.
    // Re-read the entire previous footprint through the live FULL chunk
    // route. Only unchanged dry bounds or subsets can take the short path.
    @Inject(method = "updateInWaterStateAndDoFluidPushing()Z", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;updateInWaterStateAndDoWaterCurrentPushing()V"),
        cancellable = true, require = 1, allow = 1)
    private void homelab$repeatDry(CallbackInfoReturnable<Boolean> ci) {
        var f = homelab$footprint;
        if (!ClientRenderOptions.dryFootprints || f == null || wasTouchingWater) return;
        Entity entity = (Entity)(Object)this;
        if (!(entity.level() instanceof ClientLevel level) || level.getClass() != ClientLevel.class
                || entity.isPassenger() || level.isDebug()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || !mc.isSameThread() || !f.covers(entity.getBoundingBox())) return;
        var container = SubLevelContainer.getContainer(level);
        if (container == null || container.getLoadedCount() != 0) return;
        int cx = f.x >> 4, cz = f.z >> 4;
        var getter = level.getChunkForCollisions(cx, cz);
        if (!(getter instanceof LevelChunk chunk) || chunk.getClass() != LevelChunk.class
                || chunk.getLevel() != level || chunk.getPos().x != cx || chunk.getPos().z != cz) return;
        int index = chunk.getSectionIndex(f.y);
        if (index < 0 || index >= chunk.getSections().length) return;
        var section = chunk.getSection(index);
        if (section.getClass() != LevelChunkSection.class) return;
        if (!section.hasOnlyAir() && !((CollisionSection)section.getStates()).homelab$dry(
                f.x & 15, f.y & 15, f.z & 15, f.width, f.height, f.depth)) return;
        if (homelab$traceDry) {
            if ((homelab$fluidHits & 127) == 0) {
                for (int y=f.y; y<f.y+f.height; y++) for (int z=f.z; z<f.z+f.depth; z++)
                    for (int x=f.x; x<f.x+f.width; x++)
                        if (level.getFluidState(new BlockPos(x,y,z)) != Fluids.EMPTY.defaultFluidState())
                            throw new AssertionError("Dry footprint mismatch");
                homelab$fluidChecks++;
            }
            if (++homelab$fluidHits % 5000 == 0)
                System.err.println("[Collision] dry reuse=" + homelab$fluidHits + " checked=" + homelab$fluidChecks);
        }
        ci.setReturnValue(false);
    }

    // NeoForge's no-arg scan writes only when it finds fluid. Keep the outer
    // water/eye checks, map resets and mod callbacks, even when leaving water.
    @Inject(method = "updateFluidHeightAndDoFluidPushing()V", at = @At("HEAD"),
            cancellable = true, require = 1)
    private void homelab$dryVolume(CallbackInfo ci) {
        if (!homelab$dryScan) return;
        Entity entity = (Entity)(Object)this;
        if (!(entity.level() instanceof ClientLevel level) || level.getClass() != ClientLevel.class) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || !mc.isSameThread() || level.isDebug()) return;
        if (homelab$dryType == 0) {
            homelab$dryType = (byte)(entity.getClass() == ItemEntity.class ? 1 :
                entity instanceof Mob && entity.getClass().getName().startsWith("net.minecraft.world.entity.") ? 2 : -1);
        }
        if (homelab$dryType < 0) return;
        AABB box = entity.getBoundingBox();
        // Match deflate(0.001) and the scan's exclusive ceil maxima exactly.
        if (!(box.maxX - box.minX > .002 && box.maxY - box.minY > .002 && box.maxZ - box.minZ > .002)) return;
        int x = Mth.floor(box.minX + .001), x1 = Mth.ceil(box.maxX - .001);
        int y = Mth.floor(box.minY + .001), y1 = Mth.ceil(box.maxY - .001);
        int z = Mth.floor(box.minZ + .001), z1 = Mth.ceil(box.maxZ - .001);
        if (x1 <= x || y1 <= y || z1 <= z || x >> 4 != (x1-1) >> 4
                || y >> 4 != (y1-1) >> 4 || z >> 4 != (z1-1) >> 4) return;

        // Use the live FULL chunk route (including mod routing), never a
        // cached chunk slot. Reject wrappers and remapped coordinates.
        BlockGetter getter = level.getChunkForCollisions(x >> 4, z >> 4);
        if (getter == null || getter.getClass() != LevelChunk.class) return;
        LevelChunk chunk = (LevelChunk)getter;
        if (chunk.getLevel() != level || chunk.getPos().x != x >> 4 || chunk.getPos().z != z >> 4) return;
        int index = chunk.getSectionIndex(y);
        LevelChunkSection[] sections = chunk.getSections();
        if (index < 0 || index >= sections.length) return;
        LevelChunkSection section = sections[index];
        if (section.getClass() != LevelChunkSection.class) return;
        if (!section.hasOnlyAir()) {
            int w = x1-x, h = y1-y, d = z1-z;
            if (w*h*d <= 2) {
                // Most items occupy a single cell. Avoid JNI for tiny boxes.
                var empty = Fluids.EMPTY.defaultFluidState();
                var first = section.getBlockState(x & 15, y & 15, z & 15);
                if (first.getClass() != BlockState.class || first.getFluidState() != empty) return;
                if (w*h*d == 2) {
                    var last = section.getBlockState((x1-1) & 15, (y1-1) & 15, (z1-1) & 15);
                    if (last.getClass() != BlockState.class || last.getFluidState() != empty) return;
                }
            } else {
                if (!((CollisionSection)section.getStates()).homelab$dry(x & 15, y & 15, z & 15, w, h, d)) return;
                if (homelab$traceDry) homelab$dryNative++;
            }
        }
        if (ClientRenderOptions.dryFootprints && CollisionSection.DRY != null) {
            Class<?> type = entity.getClass();
            if (type == ItemEntity.class || type == Cow.class || type == Sheep.class
                    || type == Chicken.class || type == Pig.class) {
                if (homelab$footprint == null) homelab$footprint = new CollisionSection.DryFootprint();
                homelab$footprint.set(x,y,z,x1-x,y1-y,z1-z);
            }
        }
        if (homelab$traceDry) {
            if (homelab$dryType == 1) homelab$dryItems++;
            else homelab$dryMobs++;
            if ((homelab$dryItems + homelab$dryMobs) % 2000 == 0)
                System.err.println("[Collision] dry mobs=" + homelab$dryMobs + " items=" + homelab$dryItems
                    + " native=" + homelab$dryNative);
        }
        ci.cancel();
    }

    // CollisionGetter picks the closest intersecting block center, breaking
    // ties in descending Y/Z/X order. A proven nearest hit also terminates
    // the normal movement path before its secondary, shifted-box query.
    @Inject(method = "checkSupportingBlock", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$nearestSupport(boolean grounded, Vec3 movement, CallbackInfo ci) {
        if (!HudBatch.enabled || !grounded) return;
        Entity entity = (Entity)(Object)this;
        if (!(entity instanceof Mob || entity.getClass() == ItemEntity.class)
                || !(entity.level() instanceof ClientLevel level)) return;
        Vec3 pos = entity.position();
        AABB box = entity.getBoundingBox();
        if (box.minY != pos.y || pos.x <= box.minX || pos.x >= box.maxX
                || pos.z <= box.minZ || pos.z >= box.maxZ) return;
        // Leave horizontal ties and near-ties to the complete search.
        if (Math.abs(pos.x - Math.rint(pos.x)) < 1e-7 || Math.abs(pos.z - Math.rint(pos.z)) < 1e-7)
            return;
        BlockPos support = BlockPos.containing(pos.x, pos.y, pos.z);
        BlockGetter chunk = level.getChunkForCollisions(support.getX() >> 4, support.getZ() >> 4);
        if (chunk == null) return;
        BlockState state = chunk.getBlockState(support);
        if (pos.y == support.getY()) {
            // The upper cell wins the vertical tie if its shape extends down.
            if (state.hasLargeCollisionShape()) return;
            support = support.below();
            state = chunk.getBlockState(support);
        } else if (support.getY() + 1.0 - pos.y < 1e-7) {
            return;
        }
        if (state.getBlock().hasDynamicShape()) return;
        VoxelShape shape = state.getCollisionShape(level, support, CollisionContext.of(entity));
        if (shape != Shapes.block()) {
            if (shape.isEmpty()) return;
            // Slabs, stairs and other static partial shapes use the identical
            // thin feet volume and overlap predicate as vanilla BlockCollisions.
            AABB feet = new AABB(box.minX, box.minY - 1e-6, box.minZ, box.maxX, box.minY, box.maxZ);
            if (!Shapes.joinIsNotEmpty(shape.move(support.getX(), support.getY(), support.getZ()),
                    Shapes.create(feet), BooleanOp.AND)) return;
        }
        mainSupportingBlockPos = Optional.of(support);
        onGroundNoBlocks = false;
        ci.cancel();
    }
}
