package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import com.nowcent.homelab.minecraftclient.performance.CollisionSection;
import java.util.Optional;
import java.util.List;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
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
                || box.minY != (int)box.minY || box.maxY-box.minY != .25
                || box.maxX-box.minX != .25 || box.maxZ-box.minZ != .25)
            return Entity.collideBoundingBox(entity,delta,box,world,shapes);
        // Only back off on a miss. Never reuse a positive result, since
        // a player can remove the supporting block between any two ticks.
        if (homelab$floorBackoff > 0) {
            homelab$floorBackoff--;
        } else if (homelab$supported(entity,delta,box,world)) {
            if (homelab$traceDry) {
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
    private static boolean homelab$supported(Entity entity, Vec3 delta, AABB box, Level world) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world || !mc.isSameThread() || world.isDebug()) return false;
        AABB swept = box.expandTowards(delta);
        if (world.getWorldBorder().isInsideCloseToBorder(entity,swept)) return false;
        int x = Mth.floor(swept.minX-1e-7)-1, z = Mth.floor(swept.minZ-1e-7)-1;
        int w = Mth.floor(swept.maxX+1e-7)+2-x, d = Mth.floor(swept.maxZ+1e-7)+2-z;
        int y = (int)box.minY-2;
        for (int cz=z>>4; cz<=(z+d-1)>>4; cz++) {
            for (int cx=x>>4; cx<=(x+w-1)>>4; cx++) {
                var getter = world.getChunkForCollisions(cx,cz);
                if (!(getter instanceof LevelChunk chunk) || chunk.getClass()!=LevelChunk.class
                        || chunk.getLevel()!=world || chunk.getPos().x!=cx || chunk.getPos().z!=cz) return false;
                for (int cy=y>>4; cy<=(y+3)>>4; cy++) {
                    int index = chunk.getSectionIndex(cy<<4);
                    if (index<0 || index>=chunk.getSections().length) return false;
                    LevelChunkSection section = chunk.getSection(index);
                    if (section.getClass()!=LevelChunkSection.class) return false;
                    if (section.hasOnlyAir()) {
                        if (cy == (y+1)>>4) return false;
                    } else if (!((CollisionSection)section.getStates()).homelab$floor(
                            x-(cx<<4),y-(cy<<4),z-(cz<<4),w,d)) return false;
                }
            }
        }
        return true;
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
